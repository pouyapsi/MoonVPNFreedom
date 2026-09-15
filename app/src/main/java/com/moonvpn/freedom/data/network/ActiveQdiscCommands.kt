package com.moonvpn.freedom.data.network

/** Changes only a simple root queue, preserving fq_codel parameters for rollback. */
internal object ActiveQdiscCommands {
    private val python = """
import base64, json, subprocess, sys
def run(*args):
    return subprocess.check_output(args, text=True).strip()
def current():
    routes = json.loads(run('ip', '-j', 'route', 'show', 'default'))
    if not routes or not routes[0].get('dev'):
        raise RuntimeError('No default network interface was found')
    dev = routes[0]['dev']
    queues = json.loads(run('tc', '-j', 'qdisc', 'show', 'dev', dev))
    roots = [q for q in queues if q.get('root')]
    if len(roots) != 1:
        raise RuntimeError('A single root network queue is required')
    return dev, roots[0], queues
mode = sys.argv[1]
if mode == 'restore':
    saved = json.loads(base64.b64decode(sys.argv[2]))
    if saved.get('changed'):
        subprocess.run(['tc', 'qdisc', 'replace', 'dev', saved['dev'], 'root'] + saved['args'], check=True)
else:
    dev, root, queues = current()
    kind = root['kind']
    if mode == 'inspect':
        print(kind)
    else:
        if len(queues) != 1 or kind not in ('fq', 'fq_codel'):
            raise RuntimeError('Custom/multiqueue configuration is preserved; automatic FQ replacement is not supported')
        args = [kind]
        if kind == 'fq_codel':
            options = root.get('options') or {}
            allowed = {'limit', 'flows', 'quantum', 'target', 'interval', 'memory_limit', 'ecn', 'drop_batch'}
            if set(options) - allowed:
                raise RuntimeError('Unknown queue options; refusing an incomplete rollback snapshot')
            for key, value in options.items():
                if key == 'ecn':
                    args.append('ecn' if value else 'noecn')
                else:
                    args += [key, str(value) + ('us' if key in ('target', 'interval') else '')]
        if mode == 'snapshot':
            saved = {'dev': dev, 'args': args, 'changed': kind != 'fq'}
            print(base64.b64encode(json.dumps(saved).encode()).decode())
        elif mode == 'apply' and kind != 'fq':
            subprocess.run(['tc', 'qdisc', 'replace', 'dev', dev, 'root', 'fq'], check=True)
    """.trimIndent()

    fun command(mode: String, snapshot: String = ""): String {
        require(mode in setOf("inspect", "snapshot", "apply", "restore"))
        require(snapshot.matches(Regex("[A-Za-z0-9+/=]*")))
        return "python3 - '$mode' '$snapshot' <<'MOON_QDISC'\n$python\nMOON_QDISC\n"
    }
}

"""Read-only network/Xray diagnostics; suppresses subscriber addresses and secrets."""
import getpass
import sys
import paramiko

REMOTE = r'''
import collections, json, pathlib, re, subprocess, time
def command(args):
    r=subprocess.run(args,capture_output=True,text=True,timeout=25)
    return r.stdout.strip()
def emit(key,value):
    print(key+'='+json.dumps(value))
emit('system', {'kernel':command(['uname','-r']), 'uptime':command(['uptime']),
    'time':command(['date','-Is']), 'memory':command(['free','-m'])})
emit('sysctl',command(['sysctl','net.ipv4.tcp_congestion_control','net.ipv4.tcp_available_congestion_control',
    'net.core.default_qdisc','net.ipv4.tcp_rmem','net.ipv4.tcp_wmem','net.core.rmem_max','net.core.wmem_max',
    'net.ipv4.tcp_mtu_probing','net.ipv4.tcp_fastopen']))
emit('links',json.loads(command(['ip','-j','-s','link','show'])))
emit('qdisc',json.loads(command(['tc','-j','-s','qdisc','show'])))
for p in pathlib.Path('/etc/sysctl.d').glob('*.conf'):
    values=[line.strip() for line in p.read_text(errors='replace').splitlines()
            if re.match(r'^\s*net\.(ipv4\.tcp_|core\.(default_qdisc|[rw]mem))',line)]
    if values: emit('persistent_settings',{'file':p.name,'values':values})
logs=command(['journalctl','-u','x-ui','--since','24 hours ago','--no-pager','-o','cat','-n','300'])
errors=[line for line in logs.splitlines() if re.search(r'error|warn|fail|timeout|panic',line,re.I)]
def safe(line):
    line=re.sub(r'https?://\S+','<url>',line)
    line=re.sub(r'\b(?:\d{1,3}\.){3}\d{1,3}(?::\d+)?','<ip>',line)
    line=re.sub(r'\b[0-9a-fA-F]{8}-[0-9a-fA-F-]{27,}\b','<id>',line)
    line=re.sub(r'\b[A-Za-z0-9_+/=-]{24,}\b','<redacted>',line)
    line=re.sub(r'email[:=]?\s*\S+','email=<redacted>',line)
    return line[:360]
emit('xui_recent',{'sample_lines':len(logs.splitlines()),'error_lines':len(errors),'last_errors':[safe(x) for x in errors[-10:]]})
for path in ('/usr/local/x-ui/bin/config.json','/var/log/xray/error.log','/usr/local/x-ui/bin/error.log'):
    p=pathlib.Path(path)
    if not p.exists(): continue
    if p.suffix=='.json':
        data=json.loads(p.read_text())
        emit('xray_settings',{'log':data.get('log'), 'inbounds':[{'port':i.get('port'),'protocol':i.get('protocol'),
          'sockopt':i.get('streamSettings',{}).get('sockopt')} for i in data.get('inbounds',[])],
          'outbounds':[{'protocol':o.get('protocol'),'sockopt':o.get('streamSettings',{}).get('sockopt')} for o in data.get('outbounds',[])]})
    else:
        with p.open('rb') as f:
            f.seek(max(0,p.stat().st_size-6000)); tail=f.read().decode(errors='replace')
        emit('xray_errors',{'file':str(p),'last':[safe(x) for x in tail.splitlines()[-8:]]})
sockets=command(['ss','-tinH','state','established']).splitlines()
stats=[line for line in sockets if re.search(r'\brtt:',line)]
emit('tcp_sockets',{'count':len(stats),'algorithms':dict(collections.Counter(line.strip().split()[0] for line in stats)),
 'rtt_ms':[float(m.group(1)) for line in stats if (m:=re.search(r'rtt:([0-9.]+)',line))],
 'retrans':[m.group(0) for line in stats if (m:=re.search(r'retrans:\S+',line))]})
def counters():
    lines=command(['nstat','-az']).splitlines()
    return {p[0]:int(p[1]) for line in lines if len(p:=line.split())>=2 and p[1].isdigit() and
            re.search(r'Retrans|Timeout|RcvbufErrors|SndbufErrors|InErrors|OutDiscards|LostRetransmit',p[0])}
before=counters(); time.sleep(5); after=counters()
emit('counter_delta_5s',{k:after[k]-before.get(k,0) for k in after})
emit('optimization_reports',[str(p) for p in pathlib.Path('/var/lib/moonvpn').glob('*optim*')])
'''

if __name__ == '__main__':
    ssh=paramiko.SSHClient()
    ssh.load_system_host_keys()
    ssh.set_missing_host_key_policy(paramiko.AutoAddPolicy())
    try:
        ssh.connect(sys.argv[1],username='root',password=getpass.getpass('SSH password: '),
                    timeout=20,banner_timeout=20,auth_timeout=20)
        stdin,stdout,stderr=ssh.exec_command('python3 -',timeout=60)
        stdin.write(REMOTE); stdin.channel.shutdown_write()
        print(stdout.read().decode())
        print(stderr.read().decode(),file=sys.stderr)
        sys.exit(stdout.channel.recv_exit_status())
    finally:
        ssh.close()

"""Verify Android-generated outbound JSON using the matching official Windows engine."""
import argparse
import base64
import ctypes
import json
from pathlib import Path
import socket
import socketserver
import threading


def read_exact(connection, size):
    result = b''
    while len(result) < size:
        chunk = connection.recv(size - len(result))
        if not chunk:
            raise ConnectionError('socket closed before the expected response')
        result += chunk
    return result


def engine(dll):
    library = ctypes.CDLL(str(dll.resolve()))
    library.CGoInvoke.argtypes = [ctypes.c_char_p]
    library.CGoInvoke.restype = ctypes.c_void_p
    library.CGoFree.argtypes = [ctypes.c_void_p]
    def invoke(method, payload=None):
        request = json.dumps(dict(apiVersion=1, method=method, payload=payload or {}))
        pointer = library.CGoInvoke(request.encode())
        try:
            return json.loads(ctypes.string_at(pointer))
        finally:
            library.CGoFree(pointer)
    return invoke


def prepare(invoke, directory):
    user = '00000000-0000-4000-8000-000000000001'
    key = base64.urlsafe_b64encode(bytes(range(32))).decode().rstrip('=')
    vmess = dict(v='2', ps='MoonGate VMESS_WEBSOCKET', add='example.com', port='443',
                 id=user, aid='0', net='ws', type='none', host='example.com', path='/', tls='tls')
    links = {
        'reality': f'vless://{user}@example.com:443?security=reality&sni=example.com&pbk={key}&fp=chrome&type=tcp#MoonGate%20VLESS_REALITY',
        'xhttp': f'vless://{user}@example.com:443?security=tls&sni=example.com&type=xhttp&path=%2F#MoonGate%20VLESS_XHTTP',
        'vmess': 'vmess://' + base64.b64encode(json.dumps(vmess).encode()).decode(),
        'loopback': f'vless://{user}@127.0.0.1:19443?security=none&encryption=none&type=tcp#MoonGate%20Loopback',
    }
    directory.mkdir(parents=True, exist_ok=True)
    for name, source in links.items():
        result = invoke('convertShareLinksToXrayJson', {'text': source})
        assert result['success'], (name, result)
        config = result['data']
        assert config['outbounds'][0].get('sendThrough'), name
        (directory / f'{name}-input.json').write_text(json.dumps(dict(source=source, config=config)))
        config_path = directory / f'{name}-raw.json'
        config_path.write_text(json.dumps(config))
        before = invoke('testXray', {'configPath': str(config_path.resolve())})
        assert not before['success'] and 'unable to send through' in before['error'], (name, before)
        print(f'{name}: original sendThrough failure reproduced')


def free_port():
    with socket.socket() as listener:
        listener.bind(('127.0.0.1', 0))
        return listener.getsockname()[1]


def verify(invoke, directory):
    for path in sorted(directory.glob('*-output.json')):
        config = json.loads(path.read_text())
        config.pop('env')
        config['inbounds'] = []  # Android TUN fd cannot be opened on Windows.
        runtime = directory / path.name.replace('-output', '-runtime')
        runtime.write_text(json.dumps(config))
        result = invoke('testXray', {'configPath': str(runtime.resolve())})
        assert result['success'], (path.name, result)
        print(f'{path.stem}: Android-normalized outbound accepted by native engine')

    class Target(socketserver.BaseRequestHandler):
        def handle(self):
            assert read_exact(self.request, 4) == b'PING'
            self.request.sendall(b'MOONGATE_VLESS_FORWARDING_OK')

    target = socketserver.ThreadingTCPServer(('127.0.0.1', 0), Target)
    threading.Thread(target=target.serve_forever, daemon=True).start()
    proxy_port, vless_port = free_port(), free_port()
    config = json.loads((directory / 'loopback-runtime.json').read_text())
    config['outbounds'][0]['settings']['port'] = vless_port
    allow_target = dict(action='allow', network='tcp', ip=['127.0.0.1'],
                        port=str(target.server_address[1]))
    config['outbounds'].append(dict(tag='local-direct', protocol='freedom',
                                    settings=dict(finalRules=[allow_target])))
    config['inbounds'] = [
        dict(tag='client-in', listen='127.0.0.1', port=proxy_port, protocol='socks', settings={}),
        dict(tag='server-in', listen='127.0.0.1', port=vless_port, protocol='vless',
             settings=dict(decryption='none', clients=[dict(id='00000000-0000-4000-8000-000000000001')]))]
    config['routing'] = dict(rules=[dict(type='field', inboundTag=['server-in'], outboundTag='local-direct')])
    result = invoke('runXrayFromJson', {'configJSON': json.dumps(config)})
    assert result['success'], result
    try:
        with socket.create_connection(('127.0.0.1', proxy_port), timeout=8) as client:
            client.sendall(b'\x05\x01\x00')
            assert read_exact(client, 2) == b'\x05\x00'
            client.sendall(b'\x05\x01\x00\x01\x7f\x00\x00\x01' +
                           target.server_address[1].to_bytes(2, 'big'))
            assert read_exact(client, 10)[:2] == b'\x05\x00'
            client.sendall(b'PING')
            expected = b'MOONGATE_VLESS_FORWARDING_OK'
            assert read_exact(client, len(expected)) == expected
            print('PASS: SOCKS -> Xray VLESS outbound -> local VLESS inbound -> target traffic')
    finally:
        invoke('stopXray')
        target.shutdown()


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('mode', choices=['prepare', 'verify'])
    parser.add_argument('dll', type=Path)
    parser.add_argument('fixtures', type=Path)
    args = parser.parse_args()
    (prepare if args.mode == 'prepare' else verify)(engine(args.dll), args.fixtures)

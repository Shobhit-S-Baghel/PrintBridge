"""Java transport integration tests against four loopback-only mock printers."""
import struct, threading, http.server, sys, socketserver, pathlib, tempfile, subprocess, os, ssl, socket
go=b"\x00"
payload=b"\x1b%-12345X@PJL JOB\n"+os.urandom(163859)+b"\x1b%-12345X"
seen=[]
class Raw(socketserver.StreamRequestHandler):
    def handle(self):
        data=self.rfile.read()
        if data:
            assert data==payload
            seen.append("raw")
class Presence(socketserver.StreamRequestHandler):
    def handle(self):
        assert self.rfile.read()==b""
        seen.append("presence")
class ResetAfterCopy(socketserver.StreamRequestHandler):
    def handle(self):
        # The peer receives every byte and resets once it sees EOF.
        data=self.rfile.read()
        assert data==payload
        self.request.setsockopt(socket.SOL_SOCKET,socket.SO_LINGER,struct.pack('ii',1,0))
        seen.append("reset")
        self.rfile.close()
        self.request.close()
class Reject(socketserver.StreamRequestHandler):
    def handle(self):
        assert self.rfile.readline()==b"\x02lp\n"
        self.wfile.write(b"\1")
        assert self.rfile.read()==b""
        seen.append("rejected")
class Lpr(socketserver.StreamRequestHandler):
    def handle(self):
        assert self.rfile.readline()==b"\x02lp\n"
        self.wfile.write(go)
        req=self.rfile.readline()
        if req==b"\x01\n": return
        assert req.startswith(b'\x03'+str(len(payload)).encode()+b' dfA')
        self.wfile.write(go)
        assert self.rfile.read(len(payload)+1)==payload+go
        self.wfile.write(go)
        data=self.rfile.readline()
        assert data.startswith(b'\x02')
        self.wfile.write(go)
        meta=self.rfile.read(int(data[1:].split(b' ')[0])+1)
        assert b'\nl'+req.split(b' ')[1] in meta and meta.endswith(go)
        seen.append("lpr")
        self.wfile.write(go)
class Ipp(http.server.BaseHTTPRequestHandler):
    def do_POST(self):
        assert self.path=="/ipp/print"
        body=self.rfile.read(int(self.headers['Content-Length']))
        assert self.headers['Content-Type']=="application/ipp"
        scheme='ipps' if isinstance(self.connection,ssl.SSLSocket) else 'ipp'
        assert (scheme+'://127.0.0.1:').encode() in body
        reply=body[:2]+b"\0\0"+body[4:8]
        if body[2:4]==b"\x00\x02":
            assert body.startswith(b'\1\1') and body.endswith(b"\x03"+payload) and b'application/pdf' in body[:-len(payload)]
            seen.append(scheme)
        else:
            assert body[2:4]==b"\x00\x0b" and body.endswith(b"\x03") and b'document-format-supported' in body
            if body[:2]==b'\x02\x00':
                reply=b'\x01\x01\x05\x03'+body[4:8]
                seen.append("version")
            else:
                def field(data): return struct.pack('>H',len(data))+data
                reply+=b'\4\x49'+field(b'document-format-supported')+field(b'application/pdf')
                seen.append("caps")
        reply+=b'\3'
        self.send_response(200)
        self.send_header("Content-Type","application/ipp")
        self.send_header("Content-Length",str(len(reply)))
        self.end_headers()
        self.wfile.write(reply)
servers=[]
with tempfile.TemporaryDirectory() as tmp:
    path=pathlib.Path(tmp)
    # Temporary loopback certificate and JVM trust store, both removed at exit.
    cert,key,trust=[str(path/name) for name in ('test.crt','test.key','trust.p12')]
    token=os.urandom(16).hex()
    subprocess.run(['openssl','req','-x509','-newkey','rsa:2048','-nodes','-days','1','-subj','/CN=localhost',
                    '-addext','subjectAltName=IP:127.0.0.1','-keyout',key,'-out',cert],stderr=subprocess.PIPE,check=True)
    subprocess.run(['keytool','-importcert','-alias','test','-file',cert,'-keystore',trust,
                    '-storetype','PKCS12','-storepass',token,'-noprompt'],check=True)
    for handler in (Raw,Lpr,Ipp,ResetAfterCopy,Reject,Presence,Ipp):
        server=socketserver.TCPServer(('127.0.0.1',0),handler)
        if len(servers)==6:
            ctx=ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
            ctx.load_cert_chain(cert,key)
            server.socket=ctx.wrap_socket(server.socket,server_side=True)
        servers.append(server)
        threading.Thread(target=server.serve_forever,daemon=True).start()
    (path/'doc').write_bytes(payload)
    # Only the harness substitutes loopback for the simulated LAN printer.
    src=pathlib.Path("src/org/printbridge/client/Link.java").read_text().replace("host=h;","host=\"127.0.0.1\";")
    assert 'host="127.0.0.1";' in src
    (path/'Link.java').write_text(src)
    ecj=os.environ.get('ECJ')
    comp=['java','-jar',ecj,'-proc:none','-1.8'] if ecj else ['javac','-encoding','UTF-8']
    files=['src/org/printbridge/client/'+n+'.java' for n in ('Advert','Ipp','Plan','Format','Printer')]
    subprocess.run(comp+['-encoding','UTF-8','-d',tmp,str(path/'Link.java'),'tests/Transport.java']+files,check=True)
    subprocess.run(['java','-Djavax.net.ssl.trustStore='+trust,'-Djavax.net.ssl.trustStorePassword='+token,'-cp',tmp,'org.printbridge.client.Transport',str(path/'doc')]+[str(s.server_address[1]) for s in servers],timeout=25,check=True)
    for server in servers:server.shutdown()
    assert seen==['raw','lpr','version','caps','ipp','reset','rejected','presence','version','caps','ipps'],seen

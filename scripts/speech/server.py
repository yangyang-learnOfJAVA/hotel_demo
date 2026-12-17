"""Local SenseVoice service. POST 16 kHz mono little-endian signed PCM."""
from http.server import BaseHTTPRequestHandler, HTTPServer
from pathlib import Path
import re
import numpy as np
import sherpa_onnx

folder = Path(__file__).resolve().parents[2] / '.local-work' / 'sensevoice'
recognizer = sherpa_onnx.OfflineRecognizer.from_sense_voice(
    model=str(folder / 'sensevoice.onnx'), tokens=str(folder / 'tokens.txt'),
    num_threads=3, language='zh', use_itn=True, provider='cpu')


def transcribe(data):
    samples = np.frombuffer(data, dtype='<i2').astype(np.float32) / 32768
    if np.max(np.abs(samples)) < 0.002:
        return ''
    stream = recognizer.create_stream()
    stream.accept_waveform(16000, samples)
    recognizer.decode_stream(stream)
    return re.sub(r'<\|.*?\|>', '', stream.result.text).strip()


class Handler(BaseHTTPRequestHandler):
    def do_POST(self):
        length = self.headers.get('Content-Length', '')
        if (self.path != '/recognize' or self.headers.get('Content-Type') != 'application/octet-stream'
                or not length.isdecimal() or not 2 <= int(length) <= 960000 or int(length) % 2):
            return self.send_error(400)
        self.connection.settimeout(5)
        data = self.rfile.read(int(length))
        if len(data) != int(length):
            return self.send_error(400)
        result = transcribe(data).encode()
        self.send_response(200)
        self.send_header('Content-Type', 'text/plain; charset=utf-8')
        self.send_header('Content-Length', str(len(result)))
        self.end_headers()
        self.wfile.write(result)


if __name__ == '__main__':
    HTTPServer(('127.0.0.1', 18090), Handler).serve_forever()

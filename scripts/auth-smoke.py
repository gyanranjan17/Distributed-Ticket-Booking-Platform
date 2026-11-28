"""Local smoke test: gateway and direct backend authorization, refresh rotation."""
import json
import urllib.error
import urllib.request
import uuid


def call(path, method='GET', data=None, token=None, port=8080):
    headers = {'Content-Type': 'application/json'}
    if token: headers['Authorization'] = 'Bearer ' + token
    req = urllib.request.Request(f'http://localhost:{port}' + path,
                                 data=json.dumps(data).encode() if data is not None else None, headers=headers,
                                 method=method)
    try:
        with urllib.request.urlopen(req, timeout=20) as r:
            raw = r.read();
            return r.status, json.loads(raw) if raw else None
    except urllib.error.HTTPError as e:
        return e.code, None


def expect(code, result):
    assert result[0] == code, (code, result[0]);
    return result[1]


email = f'test-{uuid.uuid4()}@example.com'
credentials = {'email': email, 'password': 'Local-test-password-123'}
a = expect(201, call('/api/auth/register', 'POST', credentials))
b = expect(200, call('/api/auth/login', 'POST', credentials))
t = b['accessToken']
expect(401, call('/api/bookings/1'))
expect(401, call('/api/bookings/1', port=8082))
expect(200, call('/api/events'))
expect(403, call('/api/events', 'POST', {}, t))
expect(403, call('/api/bookings', 'POST', {'userId': a['userId'] + 1, 'showSeatId': 1}, t))
expect(403, call('/api/shows/1/waiting-room', 'POST', {'userId': a['userId'] + 1, 'token': str(uuid.uuid4())}, t))
expect(401, call('/api/payments', 'POST', {}, port=8081))
expect(403, call('/api/payments/callback', 'POST', {}, t))
expect(200, call('/api/auth/refresh', 'POST', {'refreshToken': b['refreshToken']}))
expect(401, call('/api/auth/refresh', 'POST', {'refreshToken': b['refreshToken']}))
print('Authentication smoke checks passed')

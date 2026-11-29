"""Run against Next.js on port 3000. Creates local test data."""
import getpass
import http.cookiejar
import json
import urllib.request
import urllib.error
import uuid

jar = http.cookiejar.CookieJar()
client = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(jar))

def call(path, expected, data=None, token=None, method=None, marker=True):
    headers = {'Content-Type': 'application/json'}
    if marker:
        headers['X-Flashseat-Session'] = '1'
    if token:
        headers['Authorization'] = 'Bearer ' + token
    req = urllib.request.Request('http://localhost:3000' + path, headers=headers,
                                 data=json.dumps(data).encode() if data is not None else None,
                                 method=method or ('POST' if data is not None else 'GET'))
    try:
        with client.open(req, timeout=30) as response:
            status, raw = response.status, response.read()
    except urllib.error.HTTPError as exc:
        status, raw = exc.code, exc.read()
    assert status == expected, (path, expected, status)
    print('PASS', path, status)
    return json.loads(raw) if raw and status < 300 else None

call('/api/events', 200)
admin = call('/api/auth/browser/login', 200, {'email':'admin-smoke@flashseat.local','password':getpass.getpass('Local admin password: ')})
assert 'refreshToken' not in admin
assert any(c.name == 'flashseat_refresh' and c.has_nonstandard_attr('HttpOnly') for c in jar)
admin = call('/api/auth/browser/refresh', 200, method='POST')
token = admin['accessToken']
call('/api/auth/browser/refresh', 400, method='POST', marker=False)
event = call('/api/events', 201, {'name':'Inventory smoke '+str(uuid.uuid4()),'venue':'Test venue','totalSeats':20},token)
show = call(f"/api/events/{event['id']}/shows",201,{'startTime':'2030-01-01T10:00:00','endTime':'2030-01-01T12:00:00'},token)
assert any(s['id']==show['id'] for s in call('/api/admin/shows',200,token=token))
path=f"/api/admin/shows/{show['id']}/seats"
assert call(path,201,{'rows':2,'seatsPerRow':3,'price':500},token)['created']==6
call(path,409,{'rows':2,'seatsPerRow':3,'price':500},token)
assert len(call(f"/api/shows/{show['id']}/seats",200))==6
call(path,400,{'rows':100,'seatsPerRow':100,'price':500},token)
call('/api/auth/browser/logout',200,method='POST')
call('/api/auth/browser/refresh',401,method='POST')
user=call('/api/auth/register',201,{'email':str(uuid.uuid4())+'@example.com','password':'Local-test-password-123'})
call('/api/admin/shows',403,token=user['accessToken'])
print('Admin and browser session smoke checks passed')

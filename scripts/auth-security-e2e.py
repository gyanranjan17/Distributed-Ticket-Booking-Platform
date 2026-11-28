"""Local FlashSeat security integration checks; creates persistent test fixtures."""
from concurrent.futures import ThreadPoolExecutor
from datetime import datetime, timedelta, timezone
from getpass import getpass
import json
import time
import urllib.error
import urllib.request
import uuid


def call(path, method='GET', data=None, token=None, port=8080, admission=None):
    headers = {'Content-Type': 'application/json'}
    if token:
        headers['Authorization'] = 'Bearer ' + token
    if admission:
        headers['X-Admission-Token'] = admission
    request = urllib.request.Request(
        f'http://localhost:{port}{path}',
        data=json.dumps(data).encode() if data is not None else None,
        headers=headers, method=method,
    )
    try:
        with urllib.request.urlopen(request, timeout=20) as response:
            raw = response.read()
            return response.status, json.loads(raw) if raw else None
    except urllib.error.HTTPError as error:
        return error.code, None


def check(label, expected, result):
    status, body = result
    if status != expected:
        raise AssertionError(f'{label}: expected {expected}, got {status}')
    print(f'PASS {label} ({status})', flush=True)
    return body


def main():
    suffix = uuid.uuid4().hex[:12]
    password = 'Local-test-password-123'
    admin = check('Admin login', 200, call('/api/auth/login', 'POST', {
        'email': 'admin-smoke@flashseat.local', 'password': getpass('Local admin password: '),
    }))['accessToken']
    credentials = {'email': f'security-{suffix}@example.com', 'password': password}
    a = check('Register owner', 201, call('/api/auth/register', 'POST', credentials))
    b = check('Register other user', 201, call('/api/auth/register', 'POST', {
        'email': f'other-{suffix}@example.com', 'password': password,
    }))
    check('Duplicate registration', 409, call('/api/auth/register', 'POST', credentials))
    check('Wrong password', 401, call('/api/auth/login', 'POST', {**credentials, 'password': 'Incorrect-password'}))
    login = check('Valid login', 200, call('/api/auth/login', 'POST', credentials))
    owner, other = login['accessToken'], b['accessToken']
    parts = owner.split('.')
    parts[2] = ('A' if parts[2][0] != 'A' else 'B') + parts[2][1:]
    check('Tampered signature', 401, call('/api/bookings/1', token='.'.join(parts)))
    check('No token at gateway', 401, call('/api/bookings/1'))
    check('No token at booking', 401, call('/api/bookings/1', port=8082))
    check('No token at payment', 401, call('/api/payments', 'POST', {}, port=8081))
    check('Public catalog', 200, call('/api/events'))
    event_data = {'name': f'Security smoke {suffix}', 'venue': 'Local test venue', 'totalSeats': 2}
    check('User cannot create event', 403, call('/api/events', 'POST', event_data, owner))
    event = check('Admin creates event', 201, call('/api/events', 'POST', event_data, admin))
    start = datetime.now(timezone.utc).replace(tzinfo=None) + timedelta(days=2)
    show = check('Admin creates show', 201, call(f"/api/events/{event['id']}/shows", 'POST', {
        'startTime': start.isoformat(timespec='seconds'), 'endTime': (start + timedelta(hours=2)).isoformat(timespec='seconds'),
    }, admin))
    show_id = show['id']
    seats = []
    for index in range(2):
        seat = check('Admin creates seat', 201, call('/api/seats', 'POST', {'seatNumber': str(index + 1), 'rowLabel': 'T'}, admin))
        seats.append(check('Admin assigns seat', 201, call(f'/api/shows/{show_id}/seats', 'POST', {'seatId': seat['id'], 'price': 100}, admin))['id'])
    queue = f'/api/shows/{show_id}/waiting-room'
    admission = str(uuid.uuid4())
    check('Cannot impersonate waiting-room user', 403, call(queue, 'POST', {'userId': a['userId'], 'token': admission}, other))
    result = check('Owner joins waiting room', 200, call(queue, 'POST', {'userId': a['userId'], 'token': admission}, owner))
    assert result['status'] == 'ADMITTED', result
    request = {'userId': a['userId'], 'showSeatId': seats[0]}
    check('Cannot impersonate booking owner', 403, call('/api/bookings', 'POST', request, other, admission=admission))
    booking = check('Owner creates booking', 201, call('/api/bookings', 'POST', request, owner, admission=admission))
    booking_path = f"/api/bookings/{booking['bookingId']}"
    check('Owner reads booking', 200, call(booking_path, token=owner))
    check('Other user cannot read booking', 403, call(booking_path, token=other))
    check('Other user cannot cancel booking', 403, call(booking_path + '/cancel', 'PATCH', token=other))
    payment_data = {'bookingId': booking['bookingId'], 'amount': booking['amount'], 'idempotencyKey': str(uuid.uuid4())}
    check('Other user cannot initiate payment', 403, call('/api/payments', 'POST', payment_data, other))
    payment = check('Owner initiates payment', 201, call('/api/payments', 'POST', payment_data, owner))
    duplicate = check('Payment idempotency', 201, call('/api/payments', 'POST', payment_data, owner))
    assert duplicate['paymentId'] == payment['paymentId']
    process = f"/api/payments/{payment['paymentId']}/process"
    check('Other user cannot process payment', 403, call(process, 'POST', token=other))
    check('User cannot invoke callback', 403, call('/api/payments/callback', 'POST', {}, owner))
    paid = check('Owner processes payment', 200, call(process, 'POST', token=owner))
    assert paid['status'] == 'SUCCESS', paid
    deadline = time.monotonic() + 45
    while time.monotonic() < deadline:
        status, body = call(booking_path, token=owner)
        if status == 200 and body['status'] == 'CONFIRMED':
            print('PASS Kafka booking confirmation', flush=True)
            break
        time.sleep(1)
    else:
        raise AssertionError('Booking did not confirm within 45 seconds')
    refresh = {'refreshToken': login['refreshToken']}
    with ThreadPoolExecutor(max_workers=2) as pool:
        results = list(pool.map(lambda _: call('/api/auth/refresh', 'POST', refresh), range(2)))
    assert sorted(r[0] for r in results) == [200, 401], [r[0] for r in results]
    print('PASS Concurrent refresh: one winner', flush=True)
    rotated = next(body for status, body in results if status == 200)
    check('Refresh replay rejected', 401, call('/api/auth/refresh', 'POST', refresh))
    check('Rotated refresh works', 200, call('/api/auth/refresh', 'POST', {'refreshToken': rotated['refreshToken']}))
    check('Rotated access token works', 200, call(booking_path, token=rotated['accessToken']))
    print('All security E2E checks passed', flush=True)


if __name__ == '__main__':
    main()

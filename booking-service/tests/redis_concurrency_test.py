import json
import threading
import time
import urllib.error
import urllib.request
from collections import Counter
from concurrent.futures import ThreadPoolExecutor

URL = "http://localhost:8080/api/bookings"

SHOW_SEAT_ID = 1
TOTAL_REQUESTS = 50

barrier = threading.Barrier(TOTAL_REQUESTS)


def book_seat(request_id):
    payload = json.dumps({
        "userId": 1,
        "showSeatId": SHOW_SEAT_ID
    }).encode("utf-8")

    request = urllib.request.Request(
        URL,
        data=payload,
        headers={"Content-Type": "application/json"},
        method="POST"
    )

    barrier.wait()
    start = time.perf_counter()

    try:
        with urllib.request.urlopen(request, timeout=15) as response:
            status = response.status
            body = response.read().decode()

    except urllib.error.HTTPError as error:
        status = error.code
        body = error.read().decode()

    except Exception as error:
        status = "ERROR"
        body = str(error)

    latency = (time.perf_counter() - start) * 1000

    return status, latency, body


with ThreadPoolExecutor(max_workers=TOTAL_REQUESTS) as executor:
    results = list(executor.map(
        book_seat,
        range(TOTAL_REQUESTS)
    ))

counts = Counter(result[0] for result in results)
latencies = sorted(result[1] for result in results)

print("\n===== CONCURRENCY TEST RESULTS =====")
print(f"Total requests: {TOTAL_REQUESTS}")
print(f"Successful bookings: {counts[201]}")
print(f"Conflicts: {counts[409]}")
print(f"All response statuses: {dict(counts)}")
print(f"Average latency: {sum(latencies) / len(latencies):.2f} ms")
print(f"Maximum latency: {max(latencies):.2f} ms")

for status, latency, body in results:
    if status == 201:
        print(f"\nSuccessful booking: {body}")

passed = counts[201] == 1 and counts[409] == TOTAL_REQUESTS - 1

print("\nTEST:", "PASSED" if passed else "FAILED")

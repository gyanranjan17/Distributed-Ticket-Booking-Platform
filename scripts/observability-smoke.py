import base64
import os
import urllib.request
import urllib.error

password = os.environ["FLASHSEAT_METRICS_PASSWORD"]
assert password, "Set metrics password"
header = "Basic " + base64.b64encode(("metrics:" + password).encode()).decode()
for port in range(9080, 9084):
    url = f"http://127.0.0.1:{port}/actuator/prometheus"
    try:
        urllib.request.urlopen(url, timeout=15)
    except urllib.error.HTTPError as exc:
        assert exc.code in (401, 403), (port, exc.code)
    else:
        raise AssertionError(f"Unauthenticated metrics exposed: {port}")
    with urllib.request.urlopen(urllib.request.Request(url, headers={"Authorization": header}), timeout=15) as response:
        body = response.read().decode()
        assert response.status == 200 and "jvm_memory_used_bytes" in body, port
        if port in (9081, 9082):
            assert "flashseat_db_records" in body, port
    print(f"Port {port}: metrics protected and available")

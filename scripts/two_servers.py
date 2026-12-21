"""Run two independent JVMs against the project's Docker Redis."""
from collections import Counter
from concurrent.futures import ThreadPoolExecutor
from http.client import HTTPConnection
from pathlib import Path
from subprocess import Popen
from time import monotonic, sleep
from uuid import uuid4

PORTS = (18081, 18082)
JAR = Path("target/flowguard-0.1.0-SNAPSHOT.jar")


def request(port, client):
    conn = HTTPConnection("127.0.0.1", port, timeout=5)
    try:
        conn.request("GET", "/api/products", headers={"X-Client-Id": client})
        response = conn.getresponse()
        response.read()
        return port, response.status, response.getheader("X-RateLimit-Remaining")
    finally:
        conn.close()


def exercise():
    # Alternate ports so the second JVM must see the first one's writes.
    client = uuid4().hex
    start = monotonic()
    for i in range(6):
        port, status, remaining = request(PORTS[i % 2], client)
        print(f"{port}: HTTP {status}, remaining {remaining}")
        assert status == (200 if i < 5 else 429)
        assert remaining == str(max(4 - i, 0))
    assert monotonic() - start < 1, "Sequence crossed the refill interval"

    client = uuid4().hex
    with ThreadPoolExecutor(max_workers=30) as pool:
        start = monotonic()
        results = list(pool.map(lambda port: request(port, client), PORTS * 15))
        elapsed = monotonic() - start
    for port in PORTS:
        print(port, Counter(status for p, status, _ in results if p == port))
    totals = Counter(status for _, status, _ in results)
    print(f"Combined in {elapsed:.3f}s: {totals}")
    assert elapsed < 1, "Burst crossed the refill interval"
    assert totals == {200: 5, 429: 25}
    sleep(1.05)
    assert request(PORTS[1], client)[1] == 200
    print("Refill verified")


def main():
    processes = {}
    try:
        for port in PORTS:
            log = Path(f"target/server-{port}.log")
            with log.open("w") as output:
                processes[port] = Popen([
                    "java", "-jar", str(JAR), "--server.address=127.0.0.1",
                    f"--server.port={port}", "--bucket.capacity=5",
                    "--bucket.refill-per-second=1"
                ], stdout=output, stderr=output)
            print(f"Port {port}, PID {processes[port].pid}")
        for port, process in processes.items():
            log = Path(f"target/server-{port}.log")
            deadline = monotonic() + 30
            while "Started FlowGuard" not in log.read_text():
                if process.poll() is not None or monotonic() > deadline:
                    raise RuntimeError(f"Startup failed, check {log}")
                sleep(0.1)
            assert request(port, uuid4().hex)[1] == 200, "Check Docker Redis"
        exercise()
    finally:
        for process in processes.values():
            process.terminate()
        for process in processes.values():
            process.wait()


if __name__ == "__main__":
    main()

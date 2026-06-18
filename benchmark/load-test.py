#!/usr/bin/env python3
"""
Simple load test for TinyRateLimiter.

Usage:
    python load-test.py --url http://localhost:8080/limit --rule default --rps 1000 --duration 10

This intentionally uses only stdlib so you don't need to pip install anything.
"""

import argparse
import json
import threading
import time
import urllib.request
import urllib.error
from collections import defaultdict


def make_request(base_url, key, rule):
    """Make a single rate limit request and return the result."""
    try:
        req = urllib.request.Request(
            f"{base_url}/limit",
            data=json.dumps({"key": key, "rule": rule}).encode(),
            headers={"Content-Type": "application/json"},
            method="POST"
        )
        start = time.time()
        with urllib.request.urlopen(req, timeout=5) as resp:
            latency = (time.time() - start) * 1000  # ms
            return {
                "status": resp.status,
                "allowed": json.loads(resp.read().decode()).get("allowed", False),
                "latency_ms": latency
            }
    except urllib.error.HTTPError as e:
        return {"status": e.code, "allowed": False, "latency_ms": 0}
    except Exception as e:
        return {"status": -1, "allowed": False, "latency_ms": 0, "error": str(e)}


def worker(thread_id, base_url, rule, rps_per_thread, duration, results):
    """Worker thread that fires requests at the specified rate."""
    key = f"benchmark-user-{thread_id}"
    interval = 1.0 / rps_per_thread
    end_time = time.time() + duration

    while time.time() < end_time:
        result = make_request(base_url, key, rule)
        results.append(result)

        # Simple rate limiting (sleep to maintain target RPS)
        elapsed = time.time() - (end_time - duration)
        expected_requests = elapsed / interval
        actual_requests = len([r for r in results if r.get("latency_ms", 0) >= 0])
        if actual_requests > expected_requests:
            time.sleep(interval * 0.5)


def main():
    parser = argparse.ArgumentParser(description="TinyRateLimiter load test")
    parser.add_argument("--url", default="http://localhost:8080", help="Base URL")
    parser.add_argument("--rule", default="default", help="Rule name to test")
    parser.add_argument("--rps", type=int, default=1000, help="Target requests per second")
    parser.add_argument("--duration", type=int, default=10, help="Test duration in seconds")
    parser.add_argument("--threads", type=int, default=10, help="Number of concurrent threads")
    args = parser.parse_args()

    print(f"TinyRateLimiter Load Test")
    print(f"=" * 50)
    print(f"Target:     {args.url}")
    print(f"Rule:       {args.rule}")
    print(f"RPS:        {args.rps}")
    print(f"Duration:   {args.duration}s")
    print(f"Threads:    {args.threads}")
    print(f"=" * 50)

    results = []
    rps_per_thread = max(1, args.rps // args.threads)

    threads = []
    start_time = time.time()

    for i in range(args.threads):
        t = threading.Thread(
            target=worker,
            args=(i, args.url, args.rule, rps_per_thread, args.duration, results)
        )
        t.daemon = True
        threads.append(t)
        t.start()

    for t in threads:
        t.join()

    total_time = time.time() - start_time

    # Analyze results
    total = len(results)
    allowed = sum(1 for r in results if r.get("allowed"))
    denied = sum(1 for r in results if not r.get("allowed") and r.get("status") == 429)
    errors = sum(1 for r in results if r.get("status", 200) not in (200, 429))

    latencies = [r["latency_ms"] for r in results if r.get("latency_ms", 0) > 0]
    avg_latency = sum(latencies) / len(latencies) if latencies else 0
    max_latency = max(latencies) if latencies else 0
    p99 = sorted(latencies)[int(len(latencies) * 0.99)] if len(latencies) > 0 else 0

    actual_rps = total / total_time

    print(f"\nResults:")
    print(f"-" * 50)
    print(f"Total requests:  {total}")
    print(f"Allowed:         {allowed} ({100*allowed/total:.1f}%)")
    print(f"Denied (429):    {denied} ({100*denied/total:.1f}%)")
    print(f"Errors:          {errors}")
    print(f"Duration:        {total_time:.2f}s")
    print(f"Actual RPS:      {actual_rps:.0f}")
    print(f"Avg latency:     {avg_latency:.2f}ms")
    print(f"P99 latency:     {p99:.2f}ms")
    print(f"Max latency:     {max_latency:.2f}ms")
    print(f"-" * 50)

    if errors > 0:
        print(f"\nErrors by type:")
        error_types = defaultdict(int)
        for r in results:
            if r.get("status", 200) not in (200, 429):
                error_types[r.get("error", f"HTTP {r.get('status')}")] += 1
        for err, count in error_types.items():
            print(f"  {err}: {count}")


if __name__ == "__main__":
    main()

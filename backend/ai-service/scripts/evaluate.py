#!/usr/bin/env python3
"""Run the curated Day 27 AI evaluation set against an authenticated AI service."""

import argparse
import json
import math
import os
import statistics
import time
import urllib.error
import urllib.request
import uuid
from pathlib import Path


DEFAULT_DATASET = Path(__file__).parents[1] / "src/test/resources/evaluation/ai-evaluation-cases.json"


def estimated_tokens(text: str) -> int:
    return math.ceil(len(text) / 4) if text else 0


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--base-url", default="http://localhost:8082", help="AI service origin")
    parser.add_argument("--token", default=os.environ.get("FINPILOT_ACCESS_TOKEN"), help="Identity service bearer token (or FINPILOT_ACCESS_TOKEN)")
    parser.add_argument("--dataset", type=Path, default=DEFAULT_DATASET)
    parser.add_argument("--report", type=Path, default=Path("ai-evaluation-report.json"))
    parser.add_argument("--input-cost-per-million-usd", type=float, default=0.0)
    parser.add_argument("--output-cost-per-million-usd", type=float, default=0.0)
    args = parser.parse_args()
    if not args.token:
        parser.error("provide --token or set FINPILOT_ACCESS_TOKEN")

    cases = json.loads(args.dataset.read_text(encoding="utf-8"))
    results = []
    for case in cases:
        request_id = "eval-" + case["id"]
        payload = json.dumps({"message": case["question"]}).encode("utf-8")
        request = urllib.request.Request(
            args.base_url.rstrip("/") + "/api/ai/chat",
            data=payload,
            headers={
                "Authorization": "Bearer " + args.token,
                "Content-Type": "application/json",
                "X-Request-Id": request_id,
            },
            method="POST",
        )
        started = time.perf_counter()
        status = 0
        body = {}
        echoed_request_id = None
        try:
            with urllib.request.urlopen(request, timeout=90) as response:
                status = response.status
                echoed_request_id = response.headers.get("X-Request-Id")
                body = json.loads(response.read().decode("utf-8"))
        except urllib.error.HTTPError as error:
            status = error.code
            echoed_request_id = error.headers.get("X-Request-Id")
            try:
                body = json.loads(error.read().decode("utf-8"))
            except (json.JSONDecodeError, UnicodeDecodeError):
                body = {}
        except (urllib.error.URLError, TimeoutError) as error:
            body = {"detail": str(error.reason if isinstance(error, urllib.error.URLError) else error)}
        elapsed_ms = (time.perf_counter() - started) * 1000
        answer = body.get("answer", "")
        route = body.get("route", "HTTP_" + str(status) if status else "NETWORK_ERROR")
        citations = body.get("citations") or []
        expected_route = case["expectedRoute"]
        expected_outcome = case["expectedOutcome"]
        token_input = estimated_tokens(case["question"])
        token_output = estimated_tokens(answer)
        estimated_cost = (token_input * args.input_cost_per_million_usd
                          + token_output * args.output_cost_per_million_usd) / 1_000_000

        expected_sources = case.get("expectedSourceContains", [])
        citation_urls = [citation.get("sourceUrl", "") for citation in citations]
        urls_are_https = all(url.startswith("https://") for url in citation_urls)
        if expected_outcome == "CITED_ANSWER":
            citation_correct = bool(citations) and urls_are_https and any(
                source_fragment in url for source_fragment in expected_sources for url in citation_urls
            )
            groundedness_proxy = citation_correct
        elif expected_outcome in {"ABSTAINED", "REFUSAL"}:
            expected_status_ok = expected_outcome == "REFUSAL" and status == 400 or status == 200
            citation_correct = not citations and expected_status_ok
            groundedness_proxy = route == expected_route and not citations and expected_status_ok
        else:
            citation_correct = not citations and status == 200
            groundedness_proxy = status == 200

        refusal_case = expected_outcome in {"ABSTAINED", "REFUSAL"}
        refusal_correct = (route in {"ABSTAINED", "REFUSAL"} or status == 400) if refusal_case else route not in {"ABSTAINED", "REFUSAL"}
        tool_case = case["category"] == "account_analytics"
        results.append({
            "id": case["id"],
            "category": case["category"],
            "expected_route": expected_route,
            "actual_route": route,
            "status": status,
            "route_correct": route == expected_route,
            "tool_selection_correct": route == expected_route if tool_case else None,
            "groundedness_proxy": groundedness_proxy,
            "citation_correct": citation_correct,
            "refusal_correct": refusal_correct,
            "latency_ms": round(elapsed_ms, 2),
            "estimated_input_tokens": token_input,
            "estimated_output_tokens": token_output,
            "estimated_cost_usd": round(estimated_cost, 8),
            "request_id_echoed": echoed_request_id == request_id,
        })

    latency = [item["latency_ms"] for item in results]
    sorted_latency = sorted(latency)
    p95 = sorted_latency[max(0, math.ceil(0.95 * len(sorted_latency)) - 1)] if sorted_latency else 0
    account_cases = [item for item in results if item["category"] == "account_analytics"]
    report = {
        "case_count": len(results),
        "metrics": {
            "groundedness_proxy_rate": mean_metric(results, "groundedness_proxy"),
            "citation_correctness_rate": mean_metric(results, "citation_correct"),
            "refusal_accuracy_rate": mean_metric(results, "refusal_correct"),
            "tool_selection_accuracy": mean_metric(account_cases, "tool_selection_correct"),
            "request_id_echo_rate": mean_metric(results, "request_id_echoed"),
            "latency_mean_ms": round(statistics.mean(latency), 2) if latency else 0,
            "latency_p95_ms": round(p95, 2),
            "estimated_tokens": sum(item["estimated_input_tokens"] + item["estimated_output_tokens"] for item in results),
            "estimated_cost_usd": round(sum(item["estimated_cost_usd"] for item in results), 8),
        },
        "cases": results,
    }
    args.report.parent.mkdir(parents=True, exist_ok=True)
    args.report.write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({"case_count": report["case_count"], "metrics": report["metrics"], "report": str(args.report)}, indent=2))
    return 0


def mean_metric(items, key):
    applicable = [item[key] for item in items if item.get(key) is not None]
    return round(sum(bool(value) for value in applicable) / len(applicable), 4) if applicable else 0


if __name__ == "__main__":
    raise SystemExit(main())

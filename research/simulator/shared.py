"""All jobs share one cluster. Arrival order and relative gaps come from the trace,
but time is rescaled to reach a chosen load, so this is SEMI-SYNTHETIC."""
import heapq, json, random, statistics, sys
from simulate import acyclic, synthetic

def run(dags, arrive, workers, policy):
    events, ready, seq, busy = [], [], 0, 0  # events: (time, order, kind, job, task)
    kids, left, rank, dur, remaining, finished = {}, {}, {}, {}, [], [0] * len(dags)
    def push_event(t, kind, j, k=None):
        nonlocal seq
        seq += 1
        heapq.heappush(events, (t, seq, kind, j, k))
    for j, d in enumerate(dags):
        by = {n["key"]: n for n in d["nodes"]}
        for k, n in by.items():
            dur[j, k], left[j, k], kids[j, k] = n["duration_s"], len(n["deps"]), []
        for k, n in by.items():
            for p in n["deps"]:
                kids[j, p].append(k)
        def up(k):
            if (j, k) not in rank:
                rank[j, k] = dur[j, k] + max((up(c) for c in kids[j, k]), default=0)
            return rank[j, k]
        for k in by:
            up(k)
        remaining.append(len(by))
        push_event(arrive[j], "arrive", j)
    def push_ready(j, k):
        nonlocal seq
        seq += 1
        score = {"fifo": 0, "sjf": dur[j, k], "cp": -rank[j, k]}[policy]
        heapq.heappush(ready, (score, seq, j, k))
    while events:
        now = events[0][0]
        while events and events[0][0] == now:  # apply everything at this instant first
            _, _, kind, j, k = heapq.heappop(events)
            if kind == "arrive":
                for n in dags[j]["nodes"]:
                    if not n["deps"]:
                        push_ready(j, n["key"])
                continue
            busy -= 1
            remaining[j] -= 1
            if not remaining[j]:
                finished[j] = now - arrive[j]
            for c in kids[j, k]:
                left[j, c] -= 1
                if not left[j, c]:
                    push_ready(j, c)
        while ready and busy < workers:
            _, _, j, k = heapq.heappop(ready)
            busy += 1
            push_event(now + dur[j, k], "done", j, k)
    assert not any(remaining)
    return finished

def main():
    if len(sys.argv) > 1:
        with open(sys.argv[1]) as f:
            dags = [d for d in map(json.loads, f) if acyclic(d)]
        starts = [min(n["start"] for n in d["nodes"]) for d in dags]
        source = sys.argv[1]
    else:
        dags, source = list(synthetic(2000)), "synthetic"
        r = random.Random(2)
        starts = [r.uniform(0, 100000) for _ in dags]
    work = sum(n["duration_s"] for d in dags for n in d["nodes"])
    first, span = min(starts), (max(starts) - min(starts)) or 1
    workers = 50
    print(f"source: {source}, jobs: {len(dags)}, workers: {workers}")
    for load in (0.5, 0.8, 0.95):
        scale = work / (workers * load) / span
        arrive = [(s - first) * scale for s in starts]
        base = None
        for policy in ("fifo", "sjf", "cp"):
            times = run(dags, arrive, workers, policy)
            mean = statistics.mean(times)
            p95 = sorted(times)[int(0.95 * (len(times) - 1))]
            base = base or mean
            print(f"load={load:.2f} {policy:4} mean={mean:9.1f} p95={p95:9.1f} mean_vs_fifo={(base - mean) / base:+.1%}")

if __name__ == "__main__":
    main()

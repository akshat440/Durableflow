"""Do big jobs starve under shortest-task-first, and does aging help? (semi-synthetic)

Aging: priority = duration - a * time_waited. All waiting tasks age equally, so this is
the same order as duration + a * ready_time. a=0 is shortest first.
"""
import heapq, json, random, statistics, sys
from simulate import acyclic, synthetic

def run(dags, arrive, workers, key):
    """key(duration, ready_time) orders the ready queue, lowest first."""
    events = [(t, j, j, None) for j, t in enumerate(arrive)]
    heapq.heapify(events)
    seq, busy, ready, done = len(dags), 0, [], [0.0] * len(dags)
    info = [{n["key"]: n for n in d["nodes"]} for d in dags]
    kids = [{k: [] for k in by} for by in info]
    left = [{k: len(n["deps"]) for k, n in by.items()} for by in info]
    for j, by in enumerate(info):
        for k, n in by.items():
            for p in n["deps"]:
                kids[j][p].append(k)
    remaining = [len(by) for by in info]
    now = 0.0
    def push(j, k):
        nonlocal seq
        seq += 1
        heapq.heappush(ready, (key(info[j][k]["duration_s"], now), seq, j, k))
    while events:
        now = events[0][0]
        while events and events[0][0] == now:
            _, _, j, k = heapq.heappop(events)
            if k is None:
                for node in info[j]:
                    if not left[j][node]:
                        push(j, node)
                continue
            busy -= 1
            remaining[j] -= 1
            if not remaining[j]:
                done[j] = now - arrive[j]
            for c in kids[j][k]:
                left[j][c] -= 1
                if not left[j][c]:
                    push(j, c)
        while ready and busy < workers:
            _, _, j, k = heapq.heappop(ready)
            busy += 1
            seq += 1
            heapq.heappush(events, (now + info[j][k]["duration_s"], seq, j, k))
    assert not any(remaining)
    return done

def main():
    if len(sys.argv) > 1:
        with open(sys.argv[1]) as f:
            dags = [d for d in map(json.loads, f) if acyclic(d)]
        starts = [min(n["start"] for n in d["nodes"]) for d in dags]
    else:
        dags = list(synthetic(2000))
        r = random.Random(2)
        starts = [r.uniform(0, 100000) for _ in dags]
    work = [sum(n["duration_s"] for n in d["nodes"]) for d in dags]
    big = sorted(range(len(dags)), key=work.__getitem__)[-max(1, len(dags) // 20):]
    first, span, workers = min(starts), (max(starts) - min(starts)) or 1, 50
    print(f"jobs: {len(dags)}, largest 5%: {len(big)}. All values are times FIFO (below 1 is better)")
    policies = [("fifo", lambda d, t: t), ("shortest", lambda d, t: d)]
    policies += [(f"aging a={a}", lambda d, t, a=a: d + a * t) for a in (0.01, 0.1, 1)]
    for load in (0.5, 0.8, 0.95):
        scale = sum(work) / (workers * load) / span
        arrive = [(s - first) * scale for s in starts]
        base = None
        for name, key in policies:
            t = run(dags, arrive, workers, key)
            now = (statistics.mean(t), statistics.mean(t[j] for j in big), max(t))
            base = base or now
            a, b, c = (x / y for x, y in zip(now, base))
            print(f"load={load:.2f} {name:13} all={a:5.2f} largest={b:5.2f} worst_job={c:5.2f}")

if __name__ == "__main__":
    main()

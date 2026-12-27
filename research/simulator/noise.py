"""Shortest-job(task)-first with wrong duration estimates, on a shared cluster (semi-synthetic).

estimate = true duration * factor^u, with u drawn uniformly from [-1, 1] per task.
"""
import heapq, json, random, statistics, sys
from simulate import acyclic, synthetic

def run(dags, arrive, workers, score):
    """score[j, key] orders the ready queue (lowest first); ties go in ready order."""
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
    def push(j, k):
        nonlocal seq
        seq += 1
        heapq.heappush(ready, (score.get((j, k), 0), seq, j, k))
    while events:
        now = events[0][0]
        while events and events[0][0] == now:
            _, _, j, k = heapq.heappop(events)
            if k is None:
                for key in info[j]:
                    if not left[j][key]:
                        push(j, key)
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
    return statistics.mean(done)

def main():
    if len(sys.argv) > 1:
        with open(sys.argv[1]) as f:
            dags = [d for d in map(json.loads, f) if acyclic(d)]
        starts = [min(n["start"] for n in d["nodes"]) for d in dags]
    else:
        dags = list(synthetic(2000))
        r = random.Random(2)
        starts = [r.uniform(0, 100000) for _ in dags]
    tasks = {(j, n["key"]): n["duration_s"] for j, d in enumerate(dags) for n in d["nodes"]}
    first, span, workers = min(starts), (max(starts) - min(starts)) or 1, 50
    print(f"jobs: {len(dags)}, workers: {workers}")
    for load in (0.5, 0.8, 0.95):
        scale = sum(tasks.values()) / (workers * load) / span
        arrive = [(s - first) * scale for s in starts]
        fifo = run(dags, arrive, workers, {})
        for factor in (1, 2, 5, 10):
            gains = []
            for seed in (1, 2, 3):
                r = random.Random(seed)
                est = {t: d * factor ** r.uniform(-1, 1) for t, d in tasks.items()}
                gains.append((fifo - run(dags, arrive, workers, est)) / fifo)
            print(f"load={load:.2f} error up to {factor:2}x: lower than FIFO by "
                  f"{statistics.mean(gains):6.1%} (range {min(gains):.1%} to {max(gains):.1%})")

if __name__ == "__main__":
    main()

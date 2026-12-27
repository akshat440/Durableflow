"""Turn Alibaba 2018 batch_task.csv into one JSON DAG per line."""
import csv, json, re, sys
from collections import defaultdict

def parse(path):
    jobs = defaultdict(list)
    with open(path, newline="") as f:
        for r in csv.reader(f):
            # task_name,instance_num,job_name,task_type,status,start,end,cpu,mem
            if len(r) == 9:
                jobs[r[2]].append(r)
    for job, rows in jobs.items():
        nodes = {}
        for r in rows:
            m = re.fullmatch(r"[A-Za-z]+(\d+)((?:_\d+)*)_?", r[0])
            if not m or r[4] != "Terminated" or int(r[6]) < int(r[5]) or int(r[5]) <= 0:
                break
            nodes[m[1]] = {"key": m[1], "deps": m[2].split("_")[1:],
                           "duration_s": int(r[6]) - int(r[5]), "start": int(r[5])}
        else:
            # keep only complete jobs
            if len(nodes) == len(rows) and all(d in nodes for n in nodes.values() for d in n["deps"]):
                yield {"name": job, "nodes": list(nodes.values())}

if __name__ == "__main__":
    for dag in parse(sys.argv[1]):
        print(json.dumps(dag))

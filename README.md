<div align="center">

# ⚡ DurableFlow

### Workflows that survive dead workers, and don't pay twice

![Java](https://img.shields.io/badge/Java-21-f89820?style=for-the-badge&logo=openjdk&logoColor=white)
![Spring Boot](https://img.shields.io/badge/Spring_Boot-3.3-6db33f?style=for-the-badge&logo=springboot&logoColor=white)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-16-4169e1?style=for-the-badge&logo=postgresql&logoColor=white)
![Python](https://img.shields.io/badge/Python-Simulator-3776ab?style=for-the-badge&logo=python&logoColor=white)
[![CI](https://github.com/akshat440/Durableflow/actions/workflows/ci.yml/badge.svg)](https://github.com/akshat440/Durableflow/actions)
![Status](https://img.shields.io/badge/Status-In_development-yellow?style=for-the-badge)

[🎬 Demo](#-the-demo) · [🏗 Architecture](#-architecture) · [🚀 Quick start](#-quick-start) · [📊 Results](#-results) · [🗺 Roadmap](#-roadmap)

</div>

---

## ✨ What it does

| 🔗 DAG execution | 🔒 Fencing tokens | ♻️ Recovery | 💳 Effect Ledger |
|:---:|:---:|:---:|:---:|
| Tasks run only after their parents succeed | A stale worker’s commit is rejected | Expired leases are retried with backoff | A retried payment checks before resending |

## 🎬 The demo

> A worker charges a (fake) bank, then freezes before reporting it. What happens next?

```mermaid
sequenceDiagram
    participant A as 🧑‍🔧 Worker A
    participant S as ⚙️ Server
    participant K as 🏦 Fake bank
    participant B as 🧑‍🔧 Worker B
    A->>S: begin effect (token 1)
    A->>K: charge
    Note over A: ❄️ frozen
    Note over S: lease expires, effect is UNKNOWN
    B->>S: claim (token 2)
    B->>K: was it charged?
    K-->>B: yes
    B->>S: confirm, complete ✅
    A->>S: late report (token 1)
    S-->>A: ❌ rejected
```

## 🏗 Architecture

```mermaid
flowchart LR
    UI[🖥 Live run page] -->|REST| CP
    W[👷 Java workers] -->|REST| CP
    subgraph CP[⚙️ Control plane]
        E[Engine] --- R[Sweeper] --- F[Effect Ledger]
    end
    CP --> DB[(🐘 PostgreSQL)]
```

## 🚀 Quick start

**You need:** Java 21, Gradle 8, Docker

```bash
docker compose up -d
gradle :control-plane:test :worker-java:installDist
gradle :control-plane:bootRun
```

In two more terminals:

```bash
worker-java/build/install/worker-java/bin/worker-java
```

Open **http://localhost:8080** and click **Start payment run**.

<details>
<summary><b>🧪 Try breaking it</b> (click to expand)</summary>

1. Wait for a worker to print `CHARGED. Freeze me now`.
2. Press `Ctrl+Z` in that terminal.
3. Watch the other worker take over after about 20 seconds.
4. Type `fg` to wake the frozen worker and see it rejected.

The page should show **1 bank charge**.
</details>

## 📊 Results

Simulations on a sample of the [Alibaba 2018 cluster trace](https://github.com/alibaba/clusterdata).

**Shared cluster:** 43,483 jobs, 50 workers. Mean job completion time compared with FIFO:

| Load | 🟢 Shortest job first | 🔴 Critical path first |
|:---:|:---:|:---:|
| 50% | 40% lower | 2.4× as long |
| 80% | 75% lower | 4.3× as long |
| 95% | 85% lower | 10× as long |

> [!IMPORTANT]
> These are **semi-synthetic simulations**, not measurements of this engine. Arrival times are rescaled, task durations are known in advance, and workers are identical.

<details>
<summary><b>Single-job experiment</b></summary>

10,715 DAGs with five or more tasks, each run alone (one cyclic graph skipped). Critical path beat FIFO by 2.0%, 0.6% and 0.1% on 2, 4 and 8 workers.
</details>

<details>
<summary><b>Reproduce</b></summary>

Put `batch_task.csv` in `research/datasets/raw/`, then:

```bash
mkdir -p research/datasets/out
head -n 200000 research/datasets/raw/batch_task.csv > research/datasets/out/sample.csv
python3 research/datasets/parse_alibaba.py research/datasets/out/sample.csv > research/datasets/out/dags.jsonl
python3 research/simulator/simulate.py research/datasets/out/dags.jsonl
python3 research/simulator/shared.py research/datasets/out/dags.jsonl
```
</details>

## 🗺 Roadmap

- [x] DAG engine, leases, fencing tokens
- [x] Heartbeats, retries, crash recovery
- [x] Effect Ledger and live run page
- [x] Scheduling simulator
- [ ] Duration prediction with calibrated bounds
- [ ] gRPC worker protocol
- [ ] Authentication and tenants
- [ ] Workflow editor (Next.js)

## ⚠️ Limitations

This is a learning and research project, not production software. There is no authentication, the server is local only, and it does **not** guarantee exactly-once side effects.

<div align="center">

⭐ **Star the repo if you find it interesting**

</div>

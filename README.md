<div align="center">

<img src="https://capsule-render.vercel.app/api?type=waving&color=0:0f2027,50:2c5364,100:00b4db&height=210&section=header&text=DurableFlow&fontSize=60&fontColor=ffffff&desc=Workflows%20that%20survive%20dead%20workers&descAlignY=65" width="100%" alt="DurableFlow"/>

[![CI](https://github.com/akshat440/Durableflow/actions/workflows/ci.yml/badge.svg)](https://github.com/akshat440/Durableflow/actions)

![Java 21](https://img.shields.io/badge/Java_21-ED8B00?style=for-the-badge&logo=openjdk&logoColor=white)
![Spring Boot](https://img.shields.io/badge/Spring_Boot-6DB33F?style=for-the-badge&logo=springboot&logoColor=white)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-4169E1?style=for-the-badge&logo=postgresql&logoColor=white)
![Docker](https://img.shields.io/badge/Docker-2496ED?style=for-the-badge&logo=docker&logoColor=white)
![Gradle](https://img.shields.io/badge/Gradle-02303A?style=for-the-badge&logo=gradle&logoColor=white)
![Python](https://img.shields.io/badge/Python-3776AB?style=for-the-badge&logo=python&logoColor=white)

**A durable DAG workflow engine with crash recovery, safer retries and data-driven scheduling.**

[**Highlights**](#-highlights) &nbsp;|&nbsp; [**Demo**](#-failure-demo) &nbsp;|&nbsp; [**Architecture**](#-architecture) &nbsp;|&nbsp; [**Quick start**](#-quick-start) &nbsp;|&nbsp; [**Testing**](#-testing) &nbsp;|&nbsp; [**Research**](#-research)

<br>

| **1,000** | **0** | **43,483** |
|:---:|:---:|:---:|
| forced lease expiries | stale commits accepted | trace jobs simulated |

</div>

---

## <img src="https://api.iconify.design/lucide/sparkles.svg?color=%2300b4db" width="24" height="24" align="center" alt=""/> Highlights

<table>
<tr>
<td width="33%" align="center" valign="top">
<br><img src="https://api.iconify.design/lucide/shield-check.svg?color=%232ea043" width="40" height="40" align="center" alt=""/>
<h3>Fencing tokens</h3>
<p>A worker that lost its lease cannot commit over its replacement.</p>
</td>
<td width="33%" align="center" valign="top">
<br><img src="https://api.iconify.design/lucide/refresh-cw.svg?color=%23d29922" width="40" height="40" align="center" alt=""/>
<h3>Self-healing</h3>
<p>Heartbeats, a lease sweeper and retries with backoff and jitter.</p>
</td>
<td width="33%" align="center" valign="top">
<br><img src="https://api.iconify.design/lucide/receipt.svg?color=%23f85149" width="40" height="40" align="center" alt=""/>
<h3>Effect Ledger</h3>
<p>Intent is recorded first. A retry checks before resending.</p>
</td>
</tr>
<tr>
<td width="33%" align="center" valign="top">
<br><img src="https://api.iconify.design/lucide/list-ordered.svg?color=%23a371f7" width="40" height="40" align="center" alt=""/>
<h3>Scheduling</h3>
<p>FIFO or shortest task first, learned from past runs.</p>
</td>
<td width="33%" align="center" valign="top">
<br><img src="https://api.iconify.design/lucide/monitor.svg?color=%23388bfd" width="40" height="40" align="center" alt=""/>
<h3>Live view</h3>
<p>Watch tasks, workers, tokens and attempts as they change.</p>
</td>
<td width="33%" align="center" valign="top">
<br><img src="https://api.iconify.design/lucide/flask-conical.svg?color=%2300b4db" width="40" height="40" align="center" alt=""/>
<h3>Fault testing</h3>
<p>Forced lease expiries under concurrent load, checked in the database.</p>
</td>
</tr>
</table>

## <img src="https://api.iconify.design/lucide/circle-play.svg?color=%2300b4db" width="24" height="24" align="center" alt=""/> Failure demo

> [!TIP]
> Freeze a worker right after it charges a mock bank. The customer is still charged **once**.

```mermaid
sequenceDiagram
    autonumber
    participant A as Worker A
    participant S as Server
    participant K as Mock bank
    participant B as Worker B
    A->>S: record intent (token 1)
    A->>K: charge
    rect rgba(248, 81, 73, 0.15)
        Note over A: Worker freezes
        Note over S: Lease expires
    end
    B->>S: take over (token 2)
    B->>K: already charged?
    K-->>B: yes
    B->>S: confirm and complete
    A--xS: late report rejected
```

## <img src="https://api.iconify.design/lucide/network.svg?color=%2300b4db" width="24" height="24" align="center" alt=""/> Architecture

```mermaid
flowchart LR
    UI([Live run page]):::ui --> API
    W([Java workers]):::worker --> API
    subgraph CP [Control plane]
        API[REST API]:::core --> E[Engine and scheduler]:::core
        S[Recovery sweeper]:::warn --> E
        API --> F[Effect Ledger]:::money
    end
    E --> DB[(PostgreSQL)]:::db
    F --> DB
    classDef ui fill:#8957e5,color:#fff,stroke:none
    classDef worker fill:#1f6feb,color:#fff,stroke:none
    classDef core fill:#238636,color:#fff,stroke:none
    classDef warn fill:#9e6a03,color:#fff,stroke:none
    classDef money fill:#da3633,color:#fff,stroke:none
    classDef db fill:#334155,color:#fff,stroke:none
```

### Task lifecycle

```mermaid
stateDiagram-v2
    direction LR
    PENDING --> READY: parents succeed
    READY --> LEASED: claim
    LEASED --> RUNNING: start
    RUNNING --> SUCCEEDED: valid commit
    RUNNING --> RETRY_WAIT: failure or expiry
    LEASED --> RETRY_WAIT: expiry
    RETRY_WAIT --> READY: backoff ends
    RUNNING --> FAILED: attempts exhausted
    LEASED --> FAILED: attempts exhausted
```

## <img src="https://api.iconify.design/lucide/rocket.svg?color=%2300b4db" width="24" height="24" align="center" alt=""/> Quick start

**Requirements:** Java 21, Gradle 8, Docker

```bash
docker compose up -d
gradle :control-plane:test :worker-java:installDist
gradle :control-plane:bootRun --args='--durableflow.policy=shortest'
```

Start a worker in another terminal:

```bash
worker-java/build/install/worker-java/bin/worker-java
```

Then open **http://localhost:8080**.

<details>
<summary><b>Break it yourself</b></summary>

<br>

1. Start **two** workers and click **Start payment run**.
2. When one prints `CHARGED`, press `Ctrl+Z` in its terminal.
3. Watch the other take over in about 20 seconds.
4. Type `fg` and watch the late report get rejected.

</details>

## <img src="https://api.iconify.design/lucide/test-tube.svg?color=%2300b4db" width="24" height="24" align="center" alt=""/> Testing

Tests run against a real PostgreSQL through Testcontainers, and in GitHub Actions on every push.

| Test | What it checks |
|---|---|
| `TwoTaskRunTest` | Dependency order, repeat submission, wrong token |
| `RecoveryTest` | Takeover, retry limit, effect not resent |
| `PolicyTest` | Shortest task claimed first once history exists |
| `ChaosTest` | 300 tasks, 8 threads, 1,000 forced lease expiries, 0 stale commits |

Lease expiries in the chaos test are forced in the database; it does not kill processes.

## <img src="https://api.iconify.design/lucide/chart-column.svg?color=%2300b4db" width="24" height="24" align="center" alt=""/> Research

Trace-driven simulation on **43,483 jobs** from the [Alibaba 2018 cluster trace](https://github.com/alibaba/clusterdata), 50 workers.

**Reduction in mean job completion time, shortest task first vs FIFO**

```mermaid
xychart-beta
    x-axis ["50% load", "80% load", "95% load"]
    y-axis "Percent lower" 0 --> 100
    bar [39.9, 74.7, 84.7]
```

| Question | Finding |
|---|---|
| Does policy matter for one job alone? | Barely: critical path gains 0.1–2.0% |
| What happens on a shared cluster? | Critical path took 2.4–10× as long as FIFO |
| What if estimates are up to 10× wrong? | Still 38.6–81.6% lower than FIFO |
| Do big jobs starve? | Not here: largest 5% averaged 0.77× FIFO time at 95% load |

> [!IMPORTANT]
> **Semi-synthetic simulation, not engine benchmarks.** Arrivals are rescaled and workers are identical. Durations are exact unless the row says otherwise. The single-job test used 10,715 graphs.

## <img src="https://api.iconify.design/lucide/map.svg?color=%2300b4db" width="24" height="24" align="center" alt=""/> Roadmap

| Area | Status |
|---|:---:|
| DAG execution, leases, fencing, recovery | <img src="https://api.iconify.design/lucide/circle-check.svg?color=%232ea043" width="20" height="20" align="center" alt=""/> |
| Effect Ledger and live run page | <img src="https://api.iconify.design/lucide/circle-check.svg?color=%232ea043" width="20" height="20" align="center" alt=""/> |
| Trace experiments and selectable scheduling | <img src="https://api.iconify.design/lucide/circle-check.svg?color=%232ea043" width="20" height="20" align="center" alt=""/> |
| Chaos test and continuous integration | <img src="https://api.iconify.design/lucide/circle-check.svg?color=%232ea043" width="20" height="20" align="center" alt=""/> |
| gRPC workers and authentication | <img src="https://api.iconify.design/lucide/circle-dashed.svg?color=%238b949e" width="20" height="20" align="center" alt=""/> |
| Workflow editor in Next.js | <img src="https://api.iconify.design/lucide/circle-dashed.svg?color=%238b949e" width="20" height="20" align="center" alt=""/> |

## <img src="https://api.iconify.design/lucide/triangle-alert.svg?color=%2300b4db" width="24" height="24" align="center" alt=""/> Limitations

A learning and research project, **not production software**. No authentication, local only, and no exactly-once guarantee for side effects.

<div align="center">

<img src="https://capsule-render.vercel.app/api?type=waving&color=0:00b4db,100:0f2027&height=100&section=footer" width="100%" alt="DurableFlow"/>

</div>

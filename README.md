<div align="center">

<img src="https://capsule-render.vercel.app/api?type=waving&color=0:0f2027,50:2c5364,100:00b4db&height=200&section=header&text=DurableFlow&fontSize=60&fontColor=ffffff&desc=Workflows%20that%20survive%20dead%20workers&descAlignY=65" width="100%" alt="DurableFlow banner"/>

![Java](https://img.shields.io/badge/Java_21-ED8B00?style=for-the-badge&logo=openjdk&logoColor=white)
![Spring Boot](https://img.shields.io/badge/Spring_Boot-6DB33F?style=for-the-badge&logo=springboot&logoColor=white)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-4169E1?style=for-the-badge&logo=postgresql&logoColor=white)
![Docker](https://img.shields.io/badge/Docker-2496ED?style=for-the-badge&logo=docker&logoColor=white)
![Gradle](https://img.shields.io/badge/Gradle-02303A?style=for-the-badge&logo=gradle&logoColor=white)
![Python](https://img.shields.io/badge/Python-3776AB?style=for-the-badge&logo=python&logoColor=white)

**A durable DAG workflow engine with crash recovery, safer retries and data-driven scheduling.**

[**Highlights**](#-highlights) • [**Demo**](#-failure-demo) • [**Architecture**](#-architecture) • [**Quick start**](#-quick-start) • [**Research**](#-research) • [**Roadmap**](#-roadmap)

</div>

---

## 🌟 Highlights

<table>
<tr>
<td width="50%" valign="top">

### 🔒 Fencing tokens
A worker that lost its lease **cannot commit** over its replacement.

</td>
<td width="50%" valign="top">

### ♻️ Self-healing
Heartbeats, a lease sweeper and retries with **backoff and jitter**.

</td>
</tr>
<tr>
<td valign="top">

### 💳 Effect Ledger
Intent is recorded before a side effect. A retry **checks before resending**.

</td>
<td valign="top">

### 🧠 Smarter ordering
Choose **FIFO** or **shortest task first**, learned from past runs.

</td>
</tr>
</table>

## 🎬 Failure demo

> [!TIP]
> Freeze a worker right after it charges a (fake) bank. The customer is still charged **once**.

```mermaid
sequenceDiagram
    autonumber
    participant A as 🔵 Worker A
    participant S as ⚙️ Server
    participant K as 🏦 Bank
    participant B as 🟢 Worker B
    A->>S: record intent (token 1)
    A->>K: charge
    rect rgba(255, 80, 80, 0.15)
        Note over A: ❄️ Worker freezes
        Note over S: ⏱️ Lease expires
    end
    B->>S: take over (token 2)
    B->>K: already charged?
    K-->>B: yes
    B->>S: ✅ confirm and complete
    A--xS: late report rejected
```

## 🏗 Architecture

```mermaid
flowchart LR
    UI([🖥️ Live run page]):::ui --> API
    W([👷 Java workers]):::worker --> API
    subgraph CP [Control plane]
        API[REST API]:::core --> E[Engine and scheduler]:::core
        S[Recovery sweeper]:::warn --> E
        API --> F[Effect Ledger]:::money
    end
    E --> DB[(PostgreSQL)]:::db
    F --> DB
    classDef ui fill:#8e44ad,color:#fff,stroke:none
    classDef worker fill:#0969da,color:#fff,stroke:none
    classDef core fill:#1a7f37,color:#fff,stroke:none
    classDef warn fill:#9a6700,color:#fff,stroke:none
    classDef money fill:#cf222e,color:#fff,stroke:none
    classDef db fill:#334155,color:#fff,stroke:none
```

## 🚀 Quick start

**Requirements:** Java 21 • Gradle 8 • Docker

```bash
docker compose up -d
gradle :control-plane:test :worker-java:installDist
gradle :control-plane:bootRun --args='--durableflow.policy=shortest'
```

In another terminal, start a worker:

```bash
worker-java/build/install/worker-java/bin/worker-java
```

Then open **http://localhost:8080** 🎉

<details>
<summary>🧪 <b>Break it yourself</b></summary>

<br>

1. Start **two** workers and click **Start payment run**.
2. When one prints `CHARGED`, press `Ctrl+Z` in its terminal.
3. Watch the other take over in about 20 seconds.
4. Type `fg` and watch the late report get rejected.

</details>

## 📊 Research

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
| 📌 Does policy matter for one job alone? | Barely: critical path gains 0.1–2.0% |
| 🚦 On a shared cluster? | Critical path took 2.4–10× as long as FIFO |
| 🎯 What if estimates are 10× wrong? | Still 38.6–81.6% lower than FIFO |
| 🐘 Do big jobs starve? | Not here: largest 5% averaged 0.77× FIFO time at 95% load |

> [!IMPORTANT]
> **Semi-synthetic simulation, not engine benchmarks.** Arrivals are rescaled and workers are identical. Durations are exact unless the row says otherwise. The single-job test used 10,715 graphs.

## 🗺 Roadmap

| Status | Feature |
|:---:|---|
| ✅ | DAG execution, leases, fencing, recovery |
| ✅ | Effect Ledger and live run page |
| ✅ | Trace experiments and selectable scheduling |
| ⬜ | Continuous integration |
| ⬜ | gRPC workers and authentication |
| ⬜ | Workflow editor in Next.js |

## ⚠️ Limitations

A learning and research project, **not production software**. No authentication, local only, and no exactly-once guarantee for side effects.

<div align="center">

**⭐ If you like this project, give it a star**

<img src="https://capsule-render.vercel.app/api?type=waving&color=0:00b4db,100:0f2027&height=100&section=footer" width="100%" alt=""/>

</div>

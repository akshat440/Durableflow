# DurableFlow: step 1 (A -> B slice)
Needs Java 21, Gradle 8.x and Docker.

    docker compose up -d
    gradle :control-plane:test
    gradle :control-plane:bootRun

Not built yet: gRPC workers, heartbeats, lease-expiry sweeper, retries, auth, UI.
Claim/start/complete are engine methods only, exercised by the test.

package dev.durableflow.worker;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.*;

public class Worker {
    static final HttpClient HTTP = HttpClient.newHttpClient();
    static final String BASE = "http://127.0.0.1:8080/v1/worker";

    public static void main(String[] args) throws InterruptedException {
        UUID me = UUID.randomUUID();
        var beats = Executors.newSingleThreadScheduledExecutor();
        System.out.println("worker " + me + " waiting");
        while (true) {
            try {
                var res = post("/claim/" + me, "");
                if (res.statusCode() != 200) { Thread.sleep(1000); continue; }
                var claim = new ObjectMapper().readTree(res.body());
                String task = "/tasks/" + claim.get("taskId").asText();
                long token = claim.get("token").asLong();
                String body = "{\"token\":" + token + ",\"detail\":\"done\"}";
                String label = claim.get("nodeKey").asText() + " (token " + token + ")";
                if (post(task + "/start", body).statusCode() != 200) continue;
                System.out.println("running " + label);
                var beat = beats.scheduleAtFixedRate(() -> {
                    try {
                        if (post(task + "/heartbeat", body).statusCode() != 200)
                            System.out.println("lease lost: " + label);
                    } catch (Exception e) { System.out.println("heartbeat error: " + e); }
                }, 5, 5, TimeUnit.SECONDS);
                try {
                    if (claim.get("nodeKey").asText().equals("pay")) {
                        if (!pay(task, body)) continue;
                    } else { // stand-in for real work: a task named sleep5 takes 5 seconds
                        String name = claim.get("nodeKey").asText();
                        Thread.sleep(name.matches("sleep\\d{1,3}") ? Integer.parseInt(name.substring(5)) * 1000L : 30_000);
                    }
                } finally { beat.cancel(false); }
                boolean ok = post(task + "/complete", body).statusCode() == 200;
                System.out.println((ok ? "completed " : "REJECTED stale commit ") + label);
            } catch (InterruptedException e) {
                throw e;
            } catch (Exception e) {
                System.out.println("error: " + e);
                Thread.sleep(2000);
            }
        }
    }

    static boolean pay(String task, String body) throws Exception {
        var res = post(task + "/effect/begin", body);
        if (res.statusCode() != 200) return false;
        var d = new ObjectMapper().readTree(res.body());
        String key = d.get("key").asText(), decision = d.get("decision").asText();
        if (decision.equals("SKIP")) return true;
        if (decision.equals("EXECUTE")) {
            if (post("/fake-bank/" + key + "/charge", "").statusCode() != 200) return false;
            System.out.println("CHARGED. Freeze me now (Control+Z)");
            Thread.sleep(30_000);
        } else if (post("/fake-bank/" + key + "/count", "").body().equals("0")) {
            post(task + "/fail", body); // cannot prove what happened: never resend blindly
            return false;
        } else System.out.println("bank already has this charge, NOT charging again");
        boolean ok = post(task + "/effect/confirm", body).statusCode() == 200;
        if (!ok) System.out.println("REJECTED stale effect report");
        return true;
    }

    static HttpResponse<String> post(String path, String body) throws Exception {
        var req = HttpRequest.newBuilder(URI.create(BASE + path)).timeout(Duration.ofSeconds(5))
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body)).build();
        return HTTP.send(req, HttpResponse.BodyHandlers.ofString());
    }
}

package DatabaseService;

import Controller.ClusterAvailability;

import DatabaseService.Model.Controller.InflationRatesData.InflationSync;
import DatabaseService.Model.Controller.InflationRatesData.OfficialPrices;

import jakarta.servlet.ServletContextEvent;
import jakarta.servlet.ServletContextListener;

import org.json.JSONObject;

import java.time.*;
import java.util.concurrent.*;

/** Check immediately on application start, retaining the shared deadline across restarts. */
public final class InflationRefresh implements ServletContextListener {
    private ScheduledExecutorService executor;

    @Override
    public void contextInitialized(ServletContextEvent event) {
        if (ClusterAvailability.passive() || ClusterAvailability.serverId() == 3) return;
        executor =
                Executors.newSingleThreadScheduledExecutor(
                        work -> {
                            Thread t = new Thread(work, "sumbrim-inflation");
                            t.setDaemon(true);
                            return t;
                        });
        executor.execute(this::check);
    }

    private void check() {
        long wait = TimeUnit.MINUTES.toMillis(5);
        try {
            if (FinanceCluster.enabled() && !DatabaseInit.clusterSchemaReady()) {
                wait = 5000;
                return;
            }
            JSONObject status = transaction(null, null);
            if (status.has("claim")) {
                // Never hold database, allocator, or request admission locks across HTTP.
                var report =
                        OfficialPrices.fetch(
                                YearMonth.now(ZoneOffset.UTC), status.getJSONObject("limits"));
                if (executor.isShutdown() || Thread.currentThread().isInterrupted()) return;
                status = transaction(status.getString("claim"), report);
                System.out.println(
                        "Sumbrim inflation cycle verified="
                                + status.getInt("verified")
                                + " updated="
                                + status.getInt("updates")
                                + " review="
                                + status.getInt("review")
                                + " unavailable="
                                + status.getInt("failed"));
            }
            wait = status.getLong("wait");
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (Exception failure) {
            System.err.println(
                    "Sumbrim inflation check deferred. "
                            + DatabaseInit.initializationDiagnostic(failure));
        } finally {
            if (!executor.isShutdown()) {
                try {
                    executor.schedule(this::check, Math.max(1000, wait), TimeUnit.MILLISECONDS);
                } catch (RejectedExecutionException stopped) {
                    /* Application shutdown. */
                }
            }
        }
    }

    private static JSONObject transaction(String claim, OfficialPrices.Report report)
            throws Exception {
        ClusterAvailability.requireReady();
        if (FinanceCluster.enabled()) return FinanceCluster.get().inflation(claim, report);
        try (var connection = DatabaseInit.openPrimaryConnection()) {
            try {
                JSONObject result = InflationSync.run(connection, claim, report);
                connection.commit();
                return result;
            } catch (Exception failure) {
                connection.rollback();
                throw failure;
            }
        }
    }

    @Override
    public void contextDestroyed(ServletContextEvent event) {
        if (executor != null) executor.shutdownNow();
    }
}

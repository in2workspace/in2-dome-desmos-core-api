package es.in2.desmos.application.schedulers;

import es.in2.desmos.application.workflows.DataSyncWorkflow;
import es.in2.desmos.domain.exceptions.P2PDataSyncException;
import es.in2.desmos.infrastructure.configs.LearCredentialMachineConfig;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;

import java.time.Instant;
import java.util.UUID;

@Slf4j
@Component
@RequiredArgsConstructor
public class DataSyncScheduler {

    private final DataSyncWorkflow dataSyncWorkflow;
    private final LearCredentialMachineConfig learCredentialMachineConfig;

    @Scheduled(cron = "0 0 2 * * *")
    public Flux<Void> initializeDataSync() {
        String processId = UUID.randomUUID().toString();

        return dataSyncWorkflow.startDataSyncWorkflow(processId)
                .doFirst(() -> {
                    log.info("ProcessID: {} - Starting Data Sync cron job", processId);
                    warnIfCredentialExpires(processId);
                })
                .doOnError(error -> {
                    // An incomplete sync already logged each failed type and node; only the summary is repeated here
                    if (error instanceof P2PDataSyncException) {
                        log.warn("ProcessID: {} - Data Sync cron job incomplete: {}", processId, error.getMessage());
                    } else {
                        log.error("ProcessID: {} - Data Sync cron job failed", processId, error);
                    }
                })
                .doOnComplete(() -> log.info("ProcessID: {} - Data Sync cron job completed", processId))
                // Logged above; not propagated, otherwise Spring's reactive @Scheduled support logs it again with the
                // stack trace. Other errors keep propagating.
                .onErrorResume(P2PDataSyncException.class, error -> Flux.empty());
    }

    // Nodes run for weeks without a restart, so the warning of the startup is repeated once a day. It must never throw:
    // a failure here would stop the synchronization.
    private void warnIfCredentialExpires(String processId) {
        try {
            learCredentialMachineConfig.getLearCredentialMachineExpirationWarning(Instant.now())
                    .ifPresent(warning -> log.warn("ProcessID: {} - {}", processId, warning));
        } catch (RuntimeException e) {
            log.warn("ProcessID: {} - Could not check the LEARCredentialMachine expiration: {}", processId, e.getMessage());
        }
    }
}

package tr.edu.etu.singleton.ecsp.infrastructure.config.logging;

import org.slf4j.MDC;
import tr.edu.etu.singleton.ecsp.pipeline.PipelineEvent;
import tr.edu.etu.singleton.ecsp.pipeline.PipelineListener;

/**
 * Pattern: Observer (ConcreteObserver) - PAT-10; Adapter (Adapter, Adaptee = SLF4J MDC) - PAT-07.
 * Edge class in ecsp-app: puts ids of the running stage into the logging context of the job thread.
 */
public final class MdcPipelineListener implements PipelineListener {
  @Override
  public void on(PipelineEvent event) {
    switch (event) {
      case PipelineEvent.StageStarted s -> {
        MDC.put("applicationId", "APP-%06d".formatted(s.applicationId().value())); // display form
        MDC.put("stage", s.stage().name());
      }
      case PipelineEvent.StageFinished f -> MDC.remove("stage");
      case PipelineEvent.RunFinished r -> {
        MDC.remove("stage");
        MDC.remove("applicationId");
      }
    }
  }
}

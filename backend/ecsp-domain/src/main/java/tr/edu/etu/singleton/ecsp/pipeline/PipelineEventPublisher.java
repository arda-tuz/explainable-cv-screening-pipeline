package tr.edu.etu.singleton.ecsp.pipeline;

import java.util.List;

/**
 * Pattern: Observer (ConcreteSubject) - PAT-10. One per run; listeners fixed at construction (no attach/detach races).
 *
 * <p>Teaching points (4.14): Observer here is about which way the dependency points, the domain
 * declares the listener and the application implements it. Push model with a sealed event type,
 * so a new event kind breaks every exhaustive observer switch instead of being ignored. The variant
 * is "ConcreteSubject without runtime attach/detach; subscriptions bound to the run", and a broken
 * listener is isolated so it never fails a screening.
 */
public final class PipelineEventPublisher {
  private static final System.Logger LOG = System.getLogger(PipelineEventPublisher.class.getName());
  private static final PipelineEventPublisher SILENT =
      new PipelineEventPublisher(List.of()); // immutable: safe to share

  private final List<PipelineListener> listeners;

  public PipelineEventPublisher(List<? extends PipelineListener> listeners) {
    this.listeners = List.copyOf(listeners);
  }

  /** UC-01 import and what-if (H-6 rule 4, Sandboxed variant rule S2). */
  public static PipelineEventPublisher silent() {
    return SILENT;
  }

  public void publish(PipelineEvent event) {
    for (PipelineListener l : listeners) {
      try {
        l.on(event);
      } catch (RuntimeException e) { // a broken listener never breaks the audit
        LOG.log(
            System.Logger.Level.WARNING,
            "event=pipeline.listener.failed listener=" + l.getClass().getName());
      }
    }
  }

  @Override
  public String toString() {
    return "PipelineEventPublisher[" + listeners.size() + " listeners]";
  }
}

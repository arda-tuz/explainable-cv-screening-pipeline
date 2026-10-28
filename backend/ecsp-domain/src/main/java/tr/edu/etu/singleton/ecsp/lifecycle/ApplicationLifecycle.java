package tr.edu.etu.singleton.ecsp.lifecycle;

import java.util.Objects;
import java.util.Set;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationId;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationStatus;
import tr.edu.etu.singleton.ecsp.kernel.PipelineFailure;
import tr.edu.etu.singleton.ecsp.kernel.ReviewReason;
import tr.edu.etu.singleton.ecsp.kernel.RunKind;

/**
 * Pattern: State (Context) - PAT-12. A thin holder: callers never assign states themselves. Not thread-safe (one per
 * request/item).
 *
 * <p>State moves "what may happen now" out of every caller into the object whose state it is: sealed records give
 * per-state behaviour, per-state data and compiler-checked exhaustiveness in the one rehydration switch of {@link
 * ApplicationStates}. Unlike Strategy (PAT-03) nobody chooses a state; transitions produce it. Because the states are
 * immutable records returning the next state, this Context is rebuilt per request from the application row; it is kept
 * so that no caller ever assigns a state itself and {@link #requireAllowed} exists once.
 */
public final class ApplicationLifecycle {
  private final ApplicationId id;
  private ApplicationState state;

  public ApplicationLifecycle(ApplicationId id, ApplicationState initial) {
    this.id = Objects.requireNonNull(id);
    this.state = Objects.requireNonNull(initial);
  }

  public void importFinished(Set<ReviewReason> reasons) {
    state = state.importFinished(reasons);
  }

  public void importFailed(PipelineFailure f) {
    state = state.importFailed(f);
  }

  public void reviewConfirmed() {
    state = state.reviewConfirmed();
  }

  public void reviewRejected() {
    state = state.reviewRejected();
  }

  public ScreeningPlan planScreening() {
    return state.planScreening();
  }

  public boolean acceptsScreeningJob() {
    return state.acceptsScreeningJob();
  }

  public void screeningStarted(RunKind kind) {
    state = state.screeningStarted(kind);
  }

  public void screeningSucceeded() {
    state = state.screeningSucceeded();
  }

  public void screeningFailed(PipelineFailure f) {
    state = state.screeningFailed(f);
  }

  public boolean allows(ApplicationAction action) {
    return state.allowedActions().contains(action);
  }

  /** Already unmodifiable, in declaration order. */
  public Set<ApplicationAction> allowedActions() {
    return state.allowedActions();
  }

  public void requireAllowed(ApplicationAction action) {
    if (!allows(action)) {
      throw new LifecycleViolationException("ERR-INVALID-STATE", action.name(), state.status());
    }
  }

  public ApplicationStatus status() {
    return state.status();
  }

  public ApplicationId id() {
    return id;
  }

  /**
   * For the persistence adapter only (ArchUnit lifecycle_state_read_only_by_persistence, 4.16): 5.8.5 is written from
   * it.
   */
  public ApplicationState state() {
    return state;
  }
}

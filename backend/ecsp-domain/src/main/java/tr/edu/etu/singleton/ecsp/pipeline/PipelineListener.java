package tr.edu.etu.singleton.ecsp.pipeline;

/** Pattern: Observer (Observer) - PAT-10. Must not write to the trail and must not call back into the pipeline. */
@FunctionalInterface
public interface PipelineListener {
  void on(PipelineEvent event);
}

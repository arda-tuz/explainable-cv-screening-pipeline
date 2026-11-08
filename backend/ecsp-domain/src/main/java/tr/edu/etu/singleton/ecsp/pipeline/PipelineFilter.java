package tr.edu.etu.singleton.ecsp.pipeline;

import tr.edu.etu.singleton.ecsp.kernel.Stage;

/** Pattern: Template Method (abstract operation contract) - PAT-01; Audited Step (Step) - PAT-09 */
public sealed interface PipelineFilter permits AbstractPipelineFilter {
  Stage stage();

  void process(PipelineContext ctx);
}

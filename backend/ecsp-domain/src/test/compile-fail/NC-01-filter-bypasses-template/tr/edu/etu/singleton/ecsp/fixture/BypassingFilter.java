package tr.edu.etu.singleton.ecsp.fixture;

import tr.edu.etu.singleton.ecsp.kernel.Stage;
import tr.edu.etu.singleton.ecsp.pipeline.PipelineContext;
import tr.edu.etu.singleton.ecsp.pipeline.PipelineFilter;

/** NC-01: must NOT compile, a filter can't skip the template's audit (2.7.4, PAT-01, PAT-09). */
final class BypassingFilter implements PipelineFilter {
  @Override
  public Stage stage() {
    return Stage.PARSING;
  }

  @Override
  public void process(PipelineContext ctx) {}
}

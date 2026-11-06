package tr.edu.etu.singleton.ecsp.fixture;

import java.util.List;
import tr.edu.etu.singleton.ecsp.port.PromptVariable;
import tr.edu.etu.singleton.ecsp.port.RenderedPrompt;

/** NC-06: must NOT compile, a prompt can't skip PromptRenderer (2.7.4, PAT-21, DEC-PAT-14). */
final class ForgedRenderedPrompt {
  RenderedPrompt attempt(String system, String user, List<PromptVariable> variables) {
    return new RenderedPrompt(system, user, variables);
  }
}

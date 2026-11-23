package tr.edu.etu.singleton.ecsp.gateway;

import java.util.Objects;
import tr.edu.etu.singleton.ecsp.port.LlmAvailability;
import tr.edu.etu.singleton.ecsp.port.LlmClient;

/** Result of the assembly: the client every stage uses, plus the availability signal for UC-04 7a. */
public record LlmGateway(LlmClient client, LlmAvailability availability) {
  public LlmGateway {
    Objects.requireNonNull(client);
    Objects.requireNonNull(availability);
  }
}

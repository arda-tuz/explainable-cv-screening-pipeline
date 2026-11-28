package tr.edu.etu.singleton.ecsp.infrastructure.json;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import tr.edu.etu.singleton.ecsp.profile.MementoState;

@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, include = JsonTypeInfo.As.PROPERTY, property = "kind")
@JsonSubTypes({
  @JsonSubTypes.Type(value = MementoState.Full.class, name = "FULL"),
  @JsonSubTypes.Type(value = MementoState.Redacted.class, name = "REDACTED")
})
abstract class MementoStateMixin {}

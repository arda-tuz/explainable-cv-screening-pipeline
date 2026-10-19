package tr.edu.etu.singleton.ecsp.spec;

import java.util.*;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;

/** Pattern: Specification (Specification + composite combinators) - PAT-18 */
@FunctionalInterface
public interface Specification<T> {
  List<Violation> violationsOf(T candidate); // empty = satisfied

  default boolean isSatisfiedBy(T candidate) {
    return violationsOf(candidate).isEmpty();
  }

  default Specification<T> and(Specification<? super T> other) {
    return c -> {
      List<Violation> all = new ArrayList<>(violationsOf(c));
      all.addAll(other.violationsOf(c));
      return List.copyOf(all);
    };
  }

  /** Lift a rule about a part to a rule about the whole (e.g. parameters -> binding). */
  default <U> Specification<U> on(Function<? super U, ? extends T> part) {
    return whole -> violationsOf(part.apply(whole));
  }

  static <T> Specification<T> rule(
      String code, String path, Predicate<? super T> ok, Function<? super T, String> why) {
    return c -> ok.test(c) ? List.of() : List.of(Violation.of(code, path, why.apply(c)));
  }
}

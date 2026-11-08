# Generic pattern samples

Generic forms of the three team-defined patterns (spec 4.24 - 4.31): pattern vocabulary, not ECSP classes, not part of the Maven reactor. Sources under `patterns/<name>/`, one demo program per pattern under `demo/<name>/Demo.java`. Every import of the pattern sources is `java..`; a demo imports `java..` and its own pattern package. The demos use explicit checks and end with the line `ALL OK`; a failed check ends the command with a non-zero exit code. There is no CI step (OD-10): run the command by hand inside the dev container whenever a generic source changes (spec 4.31, open question 2).

| Pattern | Sources | Spec |
|---|---|---|
| PAT-09 Audited Step (with the Sandboxed variant) | `patterns/auditedstep/` (17 types), `demo/auditedstep/Demo.java` | 4.25.11 |
| PAT-20 Verified Oracle | `patterns/verifiedoracle/` (16 types), `demo/verifiedoracle/Demo.java` | 4.26.11 |

From the repository root, inside the dev container (or from a host terminal with `scripts/dev bash -c '...'`):

```bash
javac --release 21 -Xlint:all,-serial -Werror -d target/generic $(find docs/patterns/generic -name '*.java') && java -cp target/generic demo.auditedstep.Demo
java -cp target/generic demo.verifiedoracle.Demo
```

The Audited Step demo runs three steps, a failing step, an official replay, a redacted replay point and a sandbox replay, and checks the invariants I1 - I6 of 4.25.10.

The Verified Oracle demo asks a scripted oracle for claims about a CV and checks the rules of 4.26.5: a repair without a correction, exactly one correction with a new question id and a note made of codes and paths only, exhaustion and a refusal after a rejection keeping every paid attempt, the truncation paths `q`, `q-t1`, `q-c1` and `q`, `q-c1`, `q-c1-t1`, and the four-call worst case `q`, `q-t1`, `q-c1`, `q-c1-t1` (`truncationRetries=2`).

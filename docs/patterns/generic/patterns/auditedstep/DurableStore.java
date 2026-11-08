package patterns.auditedstep;

/** Pattern: Audited Step (DurableStore, Sandboxed variant rule S1) - PAT-09. Accepts the official trail type only. */
public interface DurableStore<S extends Snapshot> {
    void save(OfficialTrail<S> trail);
}

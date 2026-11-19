package demo.sanitizedchannel;

import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import patterns.sanitizedchannel.Clearance;
import patterns.sanitizedchannel.ClearedValue;
import patterns.sanitizedchannel.Finding;
import patterns.sanitizedchannel.Gatekeeper;
import patterns.sanitizedchannel.Inspection;
import patterns.sanitizedchannel.KeyedDigest;
import patterns.sanitizedchannel.Receipt;
import patterns.sanitizedchannel.SanitizedDocument;
import patterns.sanitizedchannel.Sanitizer;
import patterns.sanitizedchannel.SanitizerResult;
import patterns.sanitizedchannel.Scope;
import patterns.sanitizedchannel.channel.BlockedException;
import patterns.sanitizedchannel.channel.BoundaryAssembler;
import patterns.sanitizedchannel.channel.ChannelBuilder;
import patterns.sanitizedchannel.channel.ChannelInput;
import patterns.sanitizedchannel.channel.ChannelPayload;
import patterns.sanitizedchannel.channel.Message;
import patterns.sanitizedchannel.channel.Sink;
import patterns.sanitizedchannel.channel.SinkDecorator;

/**
 * Demo of PAT-21 Sanitized Channel (generic form, 4.27.11): an English CV is sanitized locally, inspected once at the
 * source, minted owner-bound and sent through a chain whose outermost layer is the boundary guard. Explicit checks of
 * rules 1 - 6 of 4.27.4 and of the four negative compile checks (as reflection checks). Prints ALL OK.
 * Run (repository root, dev container): see docs/patterns/generic/README.md.
 */
public final class Demo {

    static final String CV = """
            Mary Carter
            Backend developer, 6 years of Java and Spring.
            Mary Carter built the payment service at a fintech start-up.
            Notes: {{secret}} is how our templates looked.""";
    static final String CV_WITH_TEAM_INBOX = """
            John Miller
            Site reliability engineer. Wrote the alert bot that mails ops@acme.example on every outage.""";
    static final String TEMPLATE = "{{system}}\nPosting: {{posting}}\nCV: {{cv_text}}";
    static final String POSTING = "Senior Java developer. Apply via hr@company.com.";

    /** The raw input of the sanitizer: the candidate's known name and the extracted text. */
    record RawCv(String candidateName, String text) {
        @Override public String toString() { return "RawCv[" + text.length() + " chars]"; }
    }

    /** ConcreteSanitizer: removes every word of the candidate's name and issues digests of the removed words. */
    static final class NameSanitizer implements Sanitizer<RawCv> {
        private final KeyedDigest digest;

        NameSanitizer(KeyedDigest digest) { this.digest = digest; }

        @Override public SanitizerResult sanitize(RawCv raw) {
            String text = raw.text();
            List<String> removed = new ArrayList<>();
            for (String word : raw.candidateName().split("\\s+")) {
                text = Pattern.compile("\\b" + Pattern.quote(word) + "\\b", Pattern.CASE_INSENSITIVE).matcher(text).replaceAll("[PERSON]");
                if (word.length() >= 4) removed.add(word.toLowerCase(Locale.ROOT));     // the receipt keeps digests only
            }
            Set<String> digests = removed.stream().map(digest::digest).collect(Collectors.toSet());
            return new SanitizerResult(new SanitizedDocument(text), new Receipt(digests));
        }
    }

    /** The transport at the bottom of the chain (in ECSP: the Claude adapter); records what reached it. */
    static final class RecordingTransport implements Sink {
        final List<Message> sent = new ArrayList<>();

        @Override public String send(Message message) { sent.add(message); return "ok"; }
    }

    /** An inner layer (in ECSP: cache, budget, log); counts the calls that got below the guard. */
    static final class CountingLayer extends SinkDecorator {
        int calls;

        CountingLayer(Sink inner) { super(inner); }

        @Override public String send(Message message) { calls++; return inner.send(message); }
    }

    public static void main(String[] args) {
        Checks c = new Checks();
        KeyedDigest digest = KeyedDigest.hmacSha256("demo-only-key-not-a-secret".getBytes(StandardCharsets.UTF_8));
        Gatekeeper gate = Gatekeeper.standard(digest);
        ChannelBuilder builder = new ChannelBuilder();
        RecordingTransport transport = new RecordingTransport();
        List<CountingLayer> layers = new ArrayList<>();
        UnaryOperator<Sink> counting = s -> { CountingLayer l = new CountingLayer(s); layers.add(l); return l; };
        Sink channel = BoundaryAssembler.assemble(transport, gate, List.of(counting));

        // rule 3: the sanitizer removes the name locally and keeps keyed digests, never the name
        SanitizerResult a = new NameSanitizer(digest).sanitize(new RawCv("Mary Carter", CV));
        c.check(!a.document().text().contains("Mary") && !a.document().text().contains("Carter"), "rule 3: the name is removed");
        c.check(a.receipt().digests().size() == 2 && a.receipt().digests().stream().noneMatch(d -> d.contains("carter")),
                "rule 3: the receipt holds two digests and no name");
        c.check(!a.document().toString().contains("[PERSON]"), "the sanitized document has a redacted toString");
        Scope scopeA = new Scope("application-A", a.receipt(), Clearance.none());

        // rule 2: one inspection at the source; the sanitized CV is clean
        c.check(gate.inspect(scopeA, a.document()) instanceof Inspection.Clean, "rule 2: a clean CV passes the inspection");

        // rule 1 + 4: candidate content is scanned at egress, trusted content never; a posting e-mail is not blocked
        ClearedValue cvA = gate.mint(scopeA, a.document());
        c.check(cvA.owner().equals("application-A") && !cvA.toString().contains("Backend"), "rule 1: owner-bound, redacted toString");
        channel.send(new Message("application-A", builder.render(TEMPLATE, List.of(
                new ChannelInput.Trusted("system", "Rate the CV against the posting.", ChannelInput.Origin.SYSTEM),
                new ChannelInput.Trusted("posting", POSTING, ChannelInput.Origin.POSTING),
                new ChannelInput.Candidate("cv_text", cvA)))));
        String sentText = transport.sent.getFirst().payload().text();
        c.check(transport.sent.size() == 1 && sentText.contains("hr@company.com"), "rule 4: a trusted posting e-mail is never blocked");

        // rule 1: strict single pass; a placeholder inside candidate data stays inert
        c.check(sentText.contains("Notes: {{secret}} is how"), "rule 1: {{secret}} inside the CV stays literal text");
        c.check(transport.sent.getFirst().payload().candidateInputs().size() == 1, "rule 1: the payload keeps its tagged inputs");

        // rule 6 + 3: an oracle reason quoting a possessive surname is minted without a scan, then blocked at egress
        ClearedValue reason = gate.mintDerived(scopeA, "Carter's work on payments matches the posting.");
        int below = layers.getFirst().calls;
        BlockedException leak = expect(BlockedException.class, () -> channel.send(new Message("application-A",
                builder.render("Reasons: {{reasons}}", List.of(new ChannelInput.Candidate("reasons", reason))))));
        c.check(leak.getMessage().equals("BLOCKED") && leak.input().equals("reasons") && leak.ruleIds().equals(List.of("RECEIPT_NAME")),
                "rule 3 + 4: the receipt recognizes Carter's, rule id only");
        c.check(!leak.toString().toLowerCase(Locale.ROOT).contains("carter"), "rule 4: the block never shows the matched text");
        c.check(layers.getFirst().calls == below && transport.sent.size() == 1, "rule 4: nothing below the guard runs on a block");

        // team rule c (provenance): a value of application B in a message of application A is blocked
        SanitizerResult b = new NameSanitizer(digest).sanitize(new RawCv("John Miller", "John Miller\nData engineer, Python and Spark."));
        Scope scopeB = new Scope("application-B", b.receipt(), Clearance.none());
        ClearedValue cvB = gate.mint(scopeB, b.document());
        BlockedException foreign = expect(BlockedException.class, () -> channel.send(new Message("application-A",
                builder.render("CV: {{cv_text}}", List.of(new ChannelInput.Candidate("cv_text", cvB))))));
        c.check(foreign.getMessage().equals("PROVENANCE") && foreign.ruleIds().isEmpty(), "provenance: a foreign value is blocked");

        // rule 5: a finding the reviewer acknowledged is not raised again by the inspection or by the guard
        SanitizerResult t = new NameSanitizer(digest).sanitize(new RawCv("John Miller", CV_WITH_TEAM_INBOX));
        Scope flagged = new Scope("application-C", t.receipt(), Clearance.none());
        List<Finding> findings = gate.inspect(flagged, t.document()) instanceof Inspection.Quarantined q ? q.findings() : List.of();
        c.check(findings.size() == 1 && findings.getFirst().ruleId().equals("EMAIL"), "rule 2: the team inbox quarantines the CV");
        c.check(!findings.getFirst().key().contains("ops@acme"), "a finding key is keyed, never the matched text");
        expect(BlockedException.class, () -> sendCv(channel, builder, "application-C", gate.mint(flagged, t.document())));
        Scope confirmed = new Scope("application-C", t.receipt(),
                Clearance.confirmedByReviewer(findings.stream().map(Finding::key).collect(Collectors.toSet())));
        c.check(gate.inspect(confirmed, t.document()) instanceof Inspection.Clean, "rule 5: re-inspection after CONFIRM is clean");
        sendCv(channel, builder, "application-C", gate.mint(confirmed, t.document()));
        c.check(transport.sent.size() == 2, "rule 5: the confirmed CV is not blocked again at egress");
        BlockedException other = expect(BlockedException.class,
                () -> sendCv(channel, builder, "application-C", gate.mintDerived(confirmed, "Miller wrote the alert bot.")));
        c.check(other.ruleIds().equals(List.of("RECEIPT_NAME")), "rule 5: the clearance covers only the acknowledged key");

        // rule 1: the builder refuses duplicate, undeclared and unused inputs
        ChannelInput.Trusted id = new ChannelInput.Trusted("id", "42", ChannelInput.Origin.JAVA_DERIVED);
        c.check(expect(IllegalArgumentException.class, () -> builder.render("{{id}}", List.of(id, id))).getMessage().equals("INPUT_DUPLICATE"),
                "rule 1: duplicate input");
        c.check(expect(IllegalArgumentException.class, () -> builder.render("{{id}} {{other}}", List.of(id))).getMessage().equals("PLACEHOLDER_UNDECLARED"),
                "rule 1: undeclared placeholder");
        c.check(expect(IllegalArgumentException.class, () -> builder.render("no placeholder", List.of(id))).getMessage().equals("INPUT_UNUSED"),
                "rule 1: unused input");

        // structure: what the four negative compile checks of 4.27.11 forbid is not reachable from outside the package
        c.check(notPublic(ClearedValue.class) && notPublic(Gatekeeper.class) && notPublic(ChannelPayload.class),
                "ClearedValue, Gatekeeper and ChannelPayload have no public constructor");
        c.check(packagePrivate("patterns.sanitizedchannel.Detector") && packagePrivate("patterns.sanitizedchannel.channel.BoundaryGuard"),
                "Detector and BoundaryGuard are package-private");
        c.check(Inspection.class.isSealed() && ChannelInput.class.isSealed(), "the verdict and the inputs are sealed");

        System.out.println(c.passed + " checks passed");
        System.out.println("ALL OK");
    }

    private static void sendCv(Sink channel, ChannelBuilder builder, String owner, ClearedValue cv) {
        channel.send(new Message(owner, builder.render("CV: {{cv_text}}", List.of(new ChannelInput.Candidate("cv_text", cv)))));
    }

    private static boolean notPublic(Class<?> type) {
        return Arrays.stream(type.getDeclaredConstructors()).noneMatch(k -> Modifier.isPublic(k.getModifiers()));
    }

    private static boolean packagePrivate(String name) {
        try {
            int m = Class.forName(name).getModifiers();
            return !Modifier.isPublic(m) && !Modifier.isProtected(m) && !Modifier.isPrivate(m);
        } catch (ClassNotFoundException e) {
            throw new AssertionError("FAILED: missing " + name, e);
        }
    }

    /** Counts the explicit checks of one demo run; a failed check ends the program with a non-zero exit code. */
    private static final class Checks {
        private int passed;

        void check(boolean condition, String what) {
            if (!condition) throw new AssertionError("FAILED: " + what);
            passed++;
        }
    }

    /** Runs the action and returns the expected exception. */
    private static <E extends RuntimeException> E expect(Class<E> type, Runnable action) {
        try {
            action.run();
        } catch (RuntimeException e) {
            if (type.isInstance(e)) return type.cast(e);
            throw new AssertionError("FAILED: expected " + type.getSimpleName() + " but got " + e.getClass().getSimpleName());
        }
        throw new AssertionError("FAILED: expected " + type.getSimpleName());
    }
}

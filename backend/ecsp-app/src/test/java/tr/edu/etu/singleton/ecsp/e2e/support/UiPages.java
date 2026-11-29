package tr.edu.etu.singleton.ecsp.e2e.support;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * The locator contract of 16.17.2 as methods (role and accessible name first, {@code data-testid} where no stable
 * role or name exists). No logic. Not pattern code.
 */
public final class UiPages {
  private UiPages() {}

  private static Locator button(Page p, String name) {
    return p.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName(name).setExact(true));
  }

  private static Locator button(Page p, Pattern name) {
    return p.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName(name));
  }

  /** Login token field and submit. */
  public record LoginPage(Page page) {
    public LoginPage {
      Objects.requireNonNull(page);
    }

    public Locator tokenField() {
      return page.getByLabel("Access token");
    }

    public Locator continueButton() {
      return button(page, "Continue");
    }
  }

  /** Postings list, the new-posting dialog and the posting rows. */
  public record PostingsPage(Page page) {
    public PostingsPage {
      Objects.requireNonNull(page);
    }

    public Locator newPostingButton() {
      return button(page, "New posting");
    }

    public Locator newPostingDialog() {
      return page.getByRole(
          AriaRole.DIALOG, new Page.GetByRoleOptions().setName("New job posting"));
    }

    public Locator field(
        String label) { // "Title", "Description", "Minimum years of experience", "Requirement n"
      return page.getByLabel(label, new Page.GetByLabelOptions().setExact(true));
    }

    public Locator kindOfRequirement(int n) {
      return page.getByRole(
          AriaRole.RADIOGROUP, new Page.GetByRoleOptions().setName("Kind of requirement " + n));
    }

    public Locator addRequirementButton() {
      return button(page, "Add requirement");
    }

    public Locator createPostingButton() {
      return button(page, "Create posting");
    }

    public Locator saveChangesButton() {
      return button(page, "Save changes");
    }

    public Locator row(String title) {
      return page.getByRole(AriaRole.ROW)
          .filter(
              new Locator.FilterOptions()
                  .setHas(
                      page.getByRole(
                          AriaRole.LINK,
                          new Page.GetByRoleOptions().setName(title).setExact(true))));
    }

    public Locator actionsFor(String title) {
      return button(page, "Actions for " + title);
    }
  }

  /** Upload: browse button, hidden input, import button and per-file rows. */
  public record UploadPage(Page page) {
    public UploadPage {
      Objects.requireNonNull(page);
    }

    public Locator browseButton() {
      return button(page, "Browse files");
    }

    public Locator input() {
      return page.getByTestId("upload-input");
    }

    public Locator importButton() {
      return button(page, Pattern.compile("^Import \\d+ files?$"));
    }

    /** 1-based row; attribute {@code data-error-code} when not imported. */
    public Locator row(int n) {
      return page.getByTestId("upload-row-" + n);
    }

    public Locator viewExisting(int n) {
      return row(n)
          .getByRole(AriaRole.LINK, new Locator.GetByRoleOptions().setName("View existing"));
    }

    public Locator statusBadges() {
      return page.getByTestId("status-badge");
    }
  }

  /** Review drawer of one application. */
  public record ReviewDrawer(Page page, String displayId) {
    public ReviewDrawer {
      Objects.requireNonNull(page);
      Objects.requireNonNull(displayId);
    }

    public Locator dialog() {
      return page.getByRole(
          AriaRole.DIALOG, new Page.GetByRoleOptions().setName("Review " + displayId));
    }

    public Locator extraTerms() {
      return dialog()
          .getByRole(
              AriaRole.TEXTBOX,
              new Locator.GetByRoleOptions().setName("Additional terms to redact"));
    }

    public Locator confirmButton() {
      return dialog()
          .getByRole(
              AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Confirm and continue"));
    }

    public Locator rejectButton() {
      return dialog()
          .getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Reject application"));
    }

    public Locator anonymizedText() {
      return dialog()
          .getByRole(AriaRole.REGION, new Locator.GetByRoleOptions().setName("Anonymized CV text"));
    }

    public Locator nerUnavailableAlert() {
      return dialog()
          .getByRole(
              AriaRole.ALERT,
              new Locator.GetByRoleOptions().setName("Name detection (NER) unavailable"));
    }

    public Locator redactions() {
      return dialog().getByTestId("redaction");
    }
  }

  /** Ranking table, per-row actions, the job panel and the export. */
  public record RankingPage(Page page) {
    public RankingPage {
      Objects.requireNonNull(page);
    }

    public Locator table(String postingTitle) {
      return page.getByRole(
          AriaRole.TABLE,
          new Page.GetByRoleOptions()
              .setName("Ranked candidates for " + postingTitle + ", highest score first"));
    }

    public Locator row(String displayId) {
      return page.getByTestId("ranking-row-" + displayId);
    }

    public Locator screenButton(String displayId) {
      return button(page, "Screen " + displayId);
    }

    public Locator retryButton(String displayId) {
      return button(page, "Retry " + displayId);
    }

    public Locator reviewButton(String displayId) {
      return button(page, "Review " + displayId);
    }

    public Locator explainButton(String displayId) {
      return button(page, "Explain " + displayId);
    }

    public Locator screenAllPending() {
      return button(page, Pattern.compile("^Screen all pending \\(\\d+\\)$"));
    }

    public Locator exportMarkdown() {
      return button(page, "Export Markdown");
    }

    public Locator jobProgress() {
      return page.getByTestId("job-progress");
    }

    public Locator jobProgressBar() {
      return page.getByRole(
          AriaRole.PROGRESSBAR, new Page.GetByRoleOptions().setName("Job progress"));
    }

    public Locator statusBadge(String displayId) {
      return row(displayId).getByTestId("status-badge");
    }
  }

  /** Strategy settings and the re-score dialog. */
  public record SettingsPage(Page page) {
    public SettingsPage {
      Objects.requireNonNull(page);
    }

    public Locator strategyGroup() {
      return page.getByRole(
          AriaRole.RADIOGROUP, new Page.GetByRoleOptions().setName("Scoring strategy"));
    }

    public Locator strategy(String label) {
      return strategyGroup()
          .getByRole(AriaRole.RADIO, new Locator.GetByRoleOptions().setName(label));
    }

    public Locator weight(
        String name) { // "Required requirements", "Preferred requirements", "Experience"
      return page.getByRole(
          AriaRole.TEXTBOX, new Page.GetByRoleOptions().setName(name).setExact(true));
    }

    public Locator saveStrategy() {
      return button(page, "Save strategy");
    }

    public Locator rescoreRegion() {
      return page.getByRole(
          AriaRole.REGION, new Page.GetByRoleOptions().setName("Re-score existing applications"));
    }

    public Locator rescoreButton() {
      return rescoreRegion()
          .getByRole(
              AriaRole.BUTTON,
              new Locator.GetByRoleOptions()
                  .setName(Pattern.compile("^Re-score \\d+ applications?$")));
    }

    public Locator rescoreDialog() {
      return page.getByRole(
          AriaRole.DIALOG, new Page.GetByRoleOptions().setName("Re-score existing applications?"));
    }

    public Locator rescoreConfirm() {
      return rescoreDialog()
          .getByRole(
              AriaRole.BUTTON,
              new Locator.GetByRoleOptions()
                  .setName(Pattern.compile("^Re-score \\d+ applications?$")));
    }
  }

  /** Candidate explanation: heading, tabs, stage cards, snapshots, LLM calls and the what-if tab. */
  public record ExplanationPage(Page page) {
    public ExplanationPage {
      Objects.requireNonNull(page);
    }

    public Locator heading(String displayId) {
      return page.getByRole(
          AriaRole.HEADING,
          new Page.GetByRoleOptions().setName("Candidate " + displayId).setLevel(1));
    }

    public Locator tab(String name) { // "Timeline", "Evidence", "LLM calls", "Score", "What-if"
      return page.getByRole(AriaRole.TAB, new Page.GetByRoleOptions().setName(name).setExact(true));
    }

    public Locator stageCard(String stage) {
      return page.getByTestId("stage-" + stage);
    }

    public Locator snapshot(String stage) {
      return page.getByTestId("snapshot-" + stage);
    }

    public Locator llmCalls() {
      return page.getByTestId("llm-call");
    }

    public Locator whatIfStrategy() {
      return page.getByRole(AriaRole.COMBOBOX, new Page.GetByRoleOptions().setName("Strategy"));
    }

    public Locator whatIfModel() { // must not exist (DEC-LLM-MODEL)
      return page.getByRole(AriaRole.COMBOBOX, new Page.GetByRoleOptions().setName("Model"));
    }

    public Locator runWhatIf() {
      return button(page, "Run what-if");
    }

    public Locator whatIfResult() {
      return page.getByTestId("what-if-result");
    }
  }
}

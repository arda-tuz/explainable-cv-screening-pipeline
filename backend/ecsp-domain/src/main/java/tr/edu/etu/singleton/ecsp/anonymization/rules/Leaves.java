package tr.edu.etu.singleton.ecsp.anonymization.rules;

import static tr.edu.etu.singleton.ecsp.anonymization.rules.PiiPatterns.*;

import java.util.Objects;
import tr.edu.etu.singleton.ecsp.kernel.TokenType;

/**
 * Pattern: Composite (leaf set) - PAT-15. Creates every leaf exactly once; both trees of RuleCatalog share these
 * immutable, stateless instances. Accessors return a leaf or a small RuleGroup (ids: section 9.6.1).
 */
public final class Leaves {

  private final Lexicon lexicon;
  private final CandidateNameDetector nameDetector;

  private final AnonymizationRule email, obfuscatedEmail, ssnUs, ninoUk, iban;
  private final AnonymizationRule phoneIntl, phoneUk, phoneNanp, phoneLabeled;
  private final AnonymizationRule urlScheme, urlProfileHost, urlBareDomain, urlLabeled;
  private final AnonymizationRule addressLabelBlock,
      addressMarkerSegment,
      addressEnStreet,
      addressUkPostcode,
      addressUsZip;
  private final AnonymizationRule dobLabeled, bornEn, agePhrase;
  private final AnonymizationRule genderLine, dobLine, ageLine, photoLine, tableLabels;
  private final AnonymizationRule candidateName;
  private final AnonymizationRule personTitleBefore, personReferenceLine, personDictionaryPair;
  private final AnonymizationRule pronounsEn, titlesEn, genderedNounsEn;
  private final RuleGroup tier2;

  private Leaves(Lexicon lexicon) {
    this.lexicon = Objects.requireNonNull(lexicon);
    this.nameDetector = new CandidateNameDetector(lexicon);
    email = PatternRule.of("email", EMAIL, TokenType.EMAIL, 96);
    obfuscatedEmail =
        new PatternRule(
            "email-obfuscated", EMAIL_OBFUSCATED, TokenType.EMAIL, 94, Validators::obfuscatedEmail);
    ssnUs = PatternRule.of("ssn-us", SSN_US, TokenType.ID_NUMBER, 95);
    ninoUk = PatternRule.of("nino-uk", NINO_UK, TokenType.ID_NUMBER, 95);
    iban = new PatternRule("iban", IBAN, TokenType.ID_NUMBER, 95, Validators::iban);
    phoneIntl = PatternRule.of("phone-intl", PHONE_INTL, TokenType.PHONE, 85);
    phoneUk = PatternRule.of("phone-uk", PHONE_UK, TokenType.PHONE, 85);
    phoneNanp = PatternRule.of("phone-nanp", PHONE_NANP, TokenType.PHONE, 85);
    phoneLabeled =
        new PatternRule("phone-labeled", PHONE_LABELED, TokenType.PHONE, 84, Validators.ANY, 1);
    urlScheme = PatternRule.of("url-scheme", URL_SCHEME, TokenType.URL, 93);
    urlProfileHost = PatternRule.of("url-profile-host", URL_PROFILE_HOST, TokenType.URL, 93);
    urlBareDomain = PatternRule.of("url-bare-domain", URL_BARE_DOMAIN, TokenType.URL, 93);
    urlLabeled = PatternRule.of("url-labeled", URL_LABELED, TokenType.URL, 93);
    addressLabelBlock =
        PatternRule.of("address-label-block", ADDRESS_LABEL_BLOCK, TokenType.ADDRESS, 98);
    addressMarkerSegment =
        new PatternRule(
            "address-marker-segment",
            ADDRESS_SEGMENT,
            TokenType.ADDRESS,
            97,
            Validators::addressSegment);
    addressEnStreet = PatternRule.of("address-en-street", ADDRESS_EN_STREET, TokenType.ADDRESS, 61);
    addressUkPostcode =
        PatternRule.of("address-uk-postcode", ADDRESS_UK_POSTCODE, TokenType.ADDRESS, 60);
    addressUsZip = PatternRule.of("address-us-zip", ADDRESS_US_ZIP, TokenType.ADDRESS, 60);
    dobLabeled = PatternRule.of("dob-labeled", DOB_LABELED, TokenType.DATE_OF_BIRTH, 88);
    bornEn = PatternRule.of("born-en", BORN_EN, TokenType.DATE_OF_BIRTH, 88);
    agePhrase = PatternRule.of("age-phrase", AGE, TokenType.AGE, 88);
    genderLine = line("gender-line", L_GENDER, TokenType.PROTECTED_FIELD);
    dobLine = line("dob-line", L_DOB, TokenType.DATE_OF_BIRTH);
    ageLine = line("age-line", L_AGE, TokenType.AGE);
    photoLine = line("photo-line", L_PHOTO, TokenType.PROTECTED_FIELD);
    tableLabels =
        new ProtectedFieldLineRule("table-labels", TABLE_LABELS, TokenType.PROTECTED_FIELD, 98);
    candidateName = new CandidateNameRule("candidate-name", lexicon);
    personTitleBefore =
        PatternRule.of("person-title-before", PERSON_TITLE_BEFORE, TokenType.PERSON, 68);
    personReferenceLine = new ReferenceLineRule("person-reference-line", lexicon);
    personDictionaryPair = new DictionaryRule("person-dictionary-pair", lexicon);
    pronounsEn = new PronounRule("pronouns-en");
    titlesEn = PatternRule.of("titles-en", TITLES_EN, TokenType.GENDERED_TERM, 66);
    genderedNounsEn =
        new GenderedTermRule("gendered-nouns-en", NeutralWording.GENDERED_NOUNS_EN.keySet(), 51);
    tier2 =
        RuleGroup.of(
            "tier-2",
            line("military-line", L_MILITARY, TokenType.PROTECTED_FIELD),
            new ProtectedFieldLineRule(
                "military-status-line", MILITARY_STATUS_LINE, TokenType.PROTECTED_FIELD, 99),
            line("marital-line", L_MARITAL, TokenType.PROTECTED_FIELD),
            line("family-line", L_FAMILY, TokenType.PROTECTED_FIELD),
            line("birthplace-line", L_BIRTHPLACE, TokenType.PROTECTED_FIELD),
            line("nationality-line", L_NATIONALITY, TokenType.PROTECTED_FIELD),
            line("religion-line", L_RELIGION, TokenType.PROTECTED_FIELD),
            line("health-line", L_HEALTH, TokenType.PROTECTED_FIELD),
            line("criminal-line", L_CRIMINAL, TokenType.PROTECTED_FIELD),
            line("maiden-line", L_MAIDEN, TokenType.PROTECTED_FIELD),
            line("id-label-line", L_ID, TokenType.PROTECTED_FIELD),
            PatternRule.of("licence-issue-year", LICENCE_ISSUE_YEAR, TokenType.PROTECTED_FIELD, 90),
            new GenderedTermRule("life-event", NeutralWording.LIFE_EVENTS.keySet(), 52),
            PatternRule.of("gendered-org", GENDERED_ORG, TokenType.PROTECTED_FIELD, 51));
  }

  private static ProtectedFieldLineRule line(String id, String labels, TokenType type) {
    return new ProtectedFieldLineRule(id, labelLine(labels), type, 100);
  }

  public static Leaves standard(DictionarySource source) {
    return new Leaves(Lexicon.load(source));
  }

  public Lexicon lexicon() {
    return lexicon;
  }

  public CandidateNameDetector nameDetector() {
    return nameDetector;
  }

  public AnonymizationRule email() {
    return email;
  }

  public AnonymizationRule obfuscatedEmail() {
    return obfuscatedEmail;
  }

  public AnonymizationRule ssnUs() {
    return ssnUs;
  }

  public AnonymizationRule ninoUk() {
    return ninoUk;
  }

  public AnonymizationRule iban() {
    return iban;
  }

  public AnonymizationRule ids() {
    return RuleGroup.of("ids", ssnUs, ninoUk, iban);
  }

  public AnonymizationRule phones() {
    return RuleGroup.of("phones", phoneIntl, phoneUk, phoneNanp, phoneLabeled);
  }

  public AnonymizationRule strictPhones() {
    return RuleGroup.of("phones-strict", phoneIntl, phoneUk, phoneNanp, phoneLabeled);
  }

  public AnonymizationRule urls() {
    return RuleGroup.of("urls", urlScheme, urlProfileHost, urlBareDomain, urlLabeled);
  }

  public AnonymizationRule profileUrls() {
    return RuleGroup.of("urls-strict", urlScheme, urlProfileHost);
  }

  public AnonymizationRule address() {
    return RuleGroup.of(
        "address",
        addressLabelBlock,
        addressMarkerSegment,
        addressEnStreet,
        addressUkPostcode,
        addressUsZip);
  }

  public AnonymizationRule labeledAddress() {
    return addressLabelBlock;
  }

  public AnonymizationRule birthAndAge() {
    return RuleGroup.of("birth-and-age", dobLabeled, bornEn, agePhrase);
  }

  public AnonymizationRule labeledDob() {
    return RuleGroup.of("dob-strict", dobLabeled, bornEn);
  }

  public AnonymizationRule agePhrase() {
    return agePhrase;
  }

  public AnonymizationRule protectedLines() {
    return RuleGroup.of("protected-lines", genderLine, dobLine, ageLine, photoLine, tableLabels);
  }

  public AnonymizationRule candidateName() {
    return candidateName;
  }

  public AnonymizationRule persons() {
    return RuleGroup.of("persons", personTitleBefore, personReferenceLine, personDictionaryPair);
  }

  public AnonymizationRule titleBeforeName() {
    return personTitleBefore;
  }

  public AnonymizationRule pronounsEn() {
    return pronounsEn;
  }

  public AnonymizationRule titlesEn() {
    return titlesEn;
  }

  public AnonymizationRule genderedNounsEn() {
    return genderedNounsEn;
  }

  public RuleGroup tier2() {
    return tier2;
  }

  @Override
  public String toString() {
    return "Leaves[" + lexicon + "]";
  }
}

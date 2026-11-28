package tr.edu.etu.singleton.ecsp.anonymization.rules;

import java.util.regex.Pattern;

/**
 * Every regular expression of stage 2 and of the guard, compiled once (Pattern is immutable: no mutable static
 * state, J-5). Rules: never \b (ASCII-only for non-ASCII letters), Unicode lookarounds instead; every repetition
 * bounded; line-bound patterns use [ \t], never \s; letter-bearing patterns are CASE_INSENSITIVE | UNICODE_CASE
 * unless capitalization is the signal. Dashes are already '-' and spaces already ' ' (TextNormalizer).
 */
final class PiiPatterns {

  private PiiPatterns() {}

  static final int CI = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
  static final String NB = "(?<![\\p{L}\\p{N}_])";
  static final String NA = "(?![\\p{L}\\p{N}_])";
  static final String NB_NUM = "(?<![\\p{L}\\p{N}_])(?<!\\p{N}[./-])";
  static final String NA_NUM = "(?![\\p{L}\\p{N}_])(?![./-]\\p{N})";
  static final String APOS = "['\\u2019\\u2018\\u02BC`\\u00B4]";
  static final String BULLET = "[ \\t\\u2022\\u25CF\\u25AA\\u25E6\\u00B7*-]{0,8}";

  // ---------- e-mail ----------
  static final String EMAIL_LOCAL = "[\\p{L}\\p{N}][\\p{L}\\p{N}._%+-]{0,63}";
  static final String DOMAIN_LABEL = "[\\p{L}\\p{N}](?:[\\p{L}\\p{N}-]{0,61}[\\p{L}\\p{N}])?";
  static final Pattern EMAIL =
      Pattern.compile(
          "(?<![\\p{L}\\p{N}._%+-])"
              + EMAIL_LOCAL
              + "@"
              + DOMAIN_LABEL
              + "(?:\\."
              + DOMAIN_LABEL
              + "){0,6}\\.\\p{L}{2,24}"
              + NA,
          CI);
  static final Pattern EMAIL_OBFUSCATED =
      Pattern.compile(
          "(?<![\\p{L}\\p{N}._%+-])"
              + EMAIL_LOCAL
              + "[ \\t]{0,2}(?:@|\\(at\\)|\\[at\\]|"
              + "\\{at\\})[ \\t]{0,2}[\\p{L}\\p{N}-]{1,63}"
              + "(?:[ \\t]{0,2}(?:\\.|\\(dot\\)|\\[dot\\]|"
              + "\\{dot\\})[ \\t]{0,2}[\\p{L}\\p{N}-]{1,63}){1,4}"
              + NA,
          CI);

  // ---------- identity numbers ----------
  /** US SSN ddd-dd-dddd: area not 000, 666 or 9xx; group not 00; serial not 0000 (dashes required: fewer false positives). */
  static final Pattern SSN_US =
      Pattern.compile(
          "(?<![\\p{L}\\p{N}-])(?!000|666|"
              + "9\\d\\d)\\d{3}-(?!00)\\d{2}-(?!0000)\\d{4}(?![\\p{N}-])");

  /**
   * UK National Insurance number: excluded prefixes BG GB NK KN TN NT ZZ; first letter not D F I Q U V, second not D F I O Q
   * U V. One exception: the HMRC specimen prefix QQ (QQ 12 34 56 C), which forms and test CVs use.
   */
  static final Pattern NINO_UK =
      Pattern.compile(
          "(?<![\\p{L}\\p{N}])(?!BG|GB|NK|KN|TN|NT|"
              + "ZZ)"
              + "(?:[A-CEGHJ-PR-TW-Z][A-CEGHJ-NPR-TW-Z]|QQ)[ \\t]?\\d{2}[ \\t]?"
              + "\\d{2}[ \\t]?\\d{2}"
              + "[ \\t]?[A-D](?![\\p{L}\\p{N}])");

  static final Pattern IBAN =
      Pattern.compile(
          "(?<![\\p{L}\\p{N}])[A-Z]{2}\\d{2}(?:[ -]?[A-Z0-9]{4})"
              + "{2,7}(?:[ -]?[A-Z0-9]{1,4})?(?![\\p{L}\\p{N}])",
          Pattern.CASE_INSENSITIVE);

  // ---------- phones ----------
  static final Pattern PHONE_INTL =
      Pattern.compile(
          "(?<![\\p{N}+.,])(?:\\+|"
              + "00)[ \\t]?[1-9]\\d{0,2}(?:[ \\t.-]?\\(?\\d{1,4}\\)?)"
              + "{2,5}(?!\\p{N})");

  /**
   * UK national format: 0 + 2..4 digit code (optionally in parentheses) + two groups of 3..4 digits; a bare run of nine
   * digits without separators (078051120) is no phone number. Written with separators the pattern also catches the
   * numbers of other countries with a trunk 0 (0176 1234 5678, 061 202 700), so the length is not checked.
   */
  static final Pattern PHONE_UK =
      Pattern.compile(
          "(?<![\\p{N}+.])(?!\\d{9}(?![\\p{N}.]))(?:\\(0\\d{2,4}\\)|"
              + "0\\d{2,4})[ \\t-]?\\d{3,4}[ \\t-]?\\d{3,4}(?![\\p{N}.])");

  static final Pattern PHONE_NANP =
      Pattern.compile(
          "(?<![\\p{N}+])(?:\\(\\d{3}\\)[ \\t]?|"
              + "\\d{3}[ \\t.-])\\d{3}[ \\t.-]\\d{4}(?!\\p{N})");

  /** Group 1 is the number; the label stays in the text ("Tel: [PHONE]"). Single-letter labels need ':' or '.'. */
  static final Pattern PHONE_LABELED =
      Pattern.compile(
          "(?<!\\p{L})(?:(?:tel(?:ephone)?(?:[ \\t]*no)?|mobile|"
              + "mob|phone|cell(?:phone)?|fax|whats[ \\t]?app|"
              + "ph)[ \\t]*[:.-]?"
              + "|"
              + "[tm][ \\t]*[:.])[ \\t]*(\\+?\\(?\\d[\\d \\t()"
              + ".-]{5,19}\\d)(?!\\p{N})",
          CI);

  // ---------- dates of birth and age ----------
  static final String MONTH_EN =
      "(?:January|February|March|April|May|June|July|August|"
          + "September|October|November|December"
          + "|Jan|Feb|Mar|Apr|Jun|Jul|Aug|Sept|Sep|Oct|Nov|Dec)";
  static final String YEAR = "(?:19|20)\\d{2}";
  static final String DAY = "(?:0?[1-9]|[12]\\d|3[01])";
  static final String MONTH_NUM = "(?:0?[1-9]|1[0-2])";

  /** Day-first (UK) and month-first (US: 11/15/1992) numeric dates; a date such as 04/12/1988 matches either way. */
  static final String FULL_DATE =
      "(?:"
          + DAY
          + "[./-]"
          + MONTH_NUM
          + "[./-]"
          + YEAR
          + "|"
          + MONTH_NUM
          + "[./-]"
          + DAY
          + "[./-]"
          + YEAR
          + "|"
          + YEAR
          + "[./-]"
          + MONTH_NUM
          + "[./-]"
          + DAY
          + "|"
          + DAY
          + "(?:st|nd|rd|th)?\\.?[ \\t]+"
          + MONTH_EN
          + "\\.?,?[ \\t]+"
          + YEAR
          + "|"
          + MONTH_EN
          + "\\.?[ \\t]+"
          + DAY
          + "(?:st|nd|rd|th)?,?[ \\t]+"
          + YEAR
          + ")";

  static final Pattern DOB_LABELED =
      Pattern.compile(
          NB
              + "(?:date[ \\t]*of[ \\t]*birth|birth[ \\t]*date|"
              + "birthdate|dob|d\\.o\\.b\\.?|born(?:[ \\t]+on)?|"
              + "b\\.)[ \\t]*[:.-]?[ \\t]*"
              + "(?:\\(?"
              + FULL_DATE
              + "\\)?|"
              + MONTH_EN
              + "\\.?[ \\t]+"
              + YEAR
              + "|"
              + MONTH_NUM
              + "[./-]"
              + YEAR
              + "|"
              + YEAR
              + ")"
              + NA_NUM,
          CI);
  static final Pattern BORN_EN =
      Pattern.compile(
          NB
              + "(?:born|b\\.)[ \\t]*(?:in[ \\t]+|on[ \\t]+|:)?[ \\t]*"
              + "(?:"
              + FULL_DATE
              + "|"
              + MONTH_EN
              + "\\.?[ \\t]+"
              + YEAR
              + "|"
              + YEAR
              + ")"
              + NA_NUM,
          CI);
  static final String AGE_N = "(?:1[4-9]|[2-6]\\d|7[0-5])";
  static final Pattern AGE =
      Pattern.compile(
          NB
              + "(?:"
              + "(?:age|aged)[ \\t]*[:.-]?[ \\t]*"
              + AGE_N
              + "|"
              + AGE_N
              + "[ \\t-]{0,2}(?:years?|yrs?)[ \\t-]{0,2}old"
              + "|"
              + AGE_N
              + "[ \\t]*(?:y/o|yo)"
              + "|"
              + AGE_N
              + "[ \\t]*years?[ \\t]*of[ \\t]*age"
              + ")"
              + NA,
          CI);

  // ---------- URLs and profile handles ----------
  static final String URL_TAIL = "[^\\s<>\"'\\])}]{0,2000}[^\\s<>\"'\\])}.,;:!?]";
  static final Pattern URL_SCHEME =
      Pattern.compile("(?<![\\p{L}\\p{N}@])(?:https?://|ftp://|www\\.)" + URL_TAIL, CI);
  static final String PROFILE_HOSTS =
      "linkedin\\.com|github\\.com|gitlab\\.com|"
          + "bitbucket\\.org|twitter\\.com|x\\.com|instagram\\.com"
          + "|facebook\\.com|fb\\.com|medium\\.com|behance\\.net|"
          + "dribbble\\.com|kaggle\\.com|stackoverflow\\.com|"
          + "leetcode\\.com"
          + "|hackerrank\\.com|codeforces\\.com|t\\.me|wa\\.me|"
          + "linktr\\.ee|youtube\\.com|youtu\\.be|tiktok\\.com|"
          + "pinterest\\.com"
          + "|researchgate\\.net|scholar\\.google\\.com|orcid\\.org|"
          + "academia\\.edu|huggingface\\.co|npmjs\\.com|pypi\\.org"
          + "|codepen\\.io|replit\\.com|about\\.me|keybase\\.io|"
          + "xing\\.com|upwork\\.com|fiverr\\.com|freelancer\\.com"
          + "|[a-z0-9-]{1,63}\\.github\\.io"
          + "|[a-z0-9-]{1,63}\\.(?:wordpress|blogspot|medium|"
          + "substack|netlify|vercel|herokuapp)\\.com|"
          + "[a-z0-9-]{1,63}\\.(?:netlify|vercel)\\.app";
  static final Pattern URL_PROFILE_HOST =
      Pattern.compile(
          "(?<![\\p{L}\\p{N}@./-])(?:[a-z]{2,3}\\.)?(?:"
              + PROFILE_HOSTS
              + ")(?:/"
              + URL_TAIL
              + ")?",
          CI);
  static final Pattern URL_BARE_DOMAIN =
      Pattern.compile(
          "(?<![\\p{L}\\p{N}@./-])(?:[a-z0-9][a-z0-9-]{1,62}\\.)"
              + "{1,5}"
              + "(?:co\\.uk|org\\.uk|ac\\.uk|me\\.uk|com|org|edu|info|"
              + "biz|dev)"
              + "(?:/"
              + URL_TAIL
              + ")?(?![\\p{L}\\p{N}@-])",
          CI);
  static final Pattern URL_LABELED =
      Pattern.compile(
          "(?<!\\p{L})(?:linkedin|github|gitlab|twitter|instagram|"
              + "facebook|website|web[ \\t]*site|web|portfolio|blog|"
              + "homepage"
              + "|personal[ \\t]+(?:web[ \\t]*)?site|behance|kaggle|"
              + "medium|"
              + "stack[ \\t]*overflow)[ \\t]*:[ \\t]*(?:https?://)?@?"
              + "[\\p{L}\\p{N}_./%-]{3,100}",
          CI);

  // ---------- addresses ----------
  static final Pattern ADDRESS_LABEL_BLOCK =
      Pattern.compile(
          "(?imu)^"
              + BULLET
              + "(?:address|home[ \\t]*address|mailing[ \\t]*address|"
              + "postal[ \\t]*address|current[ \\t]*address|residence)"
              + "[ \\t]*:[^\\n]*(?:\\n(?![ \\t]*\\p{L}{2,25}[ \\t]*:)"
              + "(?=[^\\n]{0,200}?[\\d/,])[^\\n]{1,200}){0,2}");

  /**
   * Capitalization is the signal (no CASE_INSENSITIVE): "Unit 4" and "Flat 3" are markers, "unit tests" is not. Student
   * halls: Room only before a number and Halls only after a capitalized word ("Room 12, Placeholder Halls"), so the
   * Android library Room and "Room booking app" are no markers; one marker alone never triggers (Validators).
   */
  static final Pattern ADDRESS_MARKER =
      Pattern.compile(
          NB
              + "(?:Street|St\\.|Road|Rd\\.|Avenue|Ave\\.|Lane|Ln\\.|"
              + "Drive|Dr\\.(?=[ \\t]*,)|Flat|Apartment|Apt\\.?|Suite|"
              + "Ste\\."
              + "|Unit|Room(?=[ \\t]{1,2}\\d)|Floor|Fl\\.|Building|Bldg\\.|"
              + "(?<=\\p{Lu}\\p{Ll}{1,30}[ \\t])Halls|"
              + "P\\.?[ \\t]?O\\.?[ \\t]Box|Postcode|Post[ \\t]Code|"
              + "Zip(?:[ \\t]Code)?|ZIP)"
              + "(?!\\p{L})");

  /** A run of words separated by single spaces, delimited by | bullet ; tab, two spaces or a line break. */
  static final Pattern ADDRESS_SEGMENT =
      Pattern.compile(
          "[^|\\u2022\\u00B7;\\t\\n ]{1,200}(?: [^|" + "\\u2022\\u00B7;\\t\\n ]{1,200}){0,40}");

  /**
   * House number, 1..4 capitalized words and a street type. The UK types that are also ordinary words ("Market Close",
   * "In A Row") count only in the address shape "7 Dummy Close, Bristol": a comma and a town or postcode after the type.
   */
  static final Pattern ADDRESS_EN_STREET =
      Pattern.compile(
          NB
              + "\\d{1,5}[A-Za-z]?[ \\t]+(?:\\p{Lu}[\\p{L}'.-]{0,30}[ \\"
              + "t]+){1,4}"
              + "(?:(?:Street|St|Avenue|Ave|Road|Rd|Boulevard|Blvd|Lane|Ln|"
              + "Drive|Dr|Court|Ct|Way|Place|Pl|Square|Sq|Terrace|"
              + "Highway|Hwy)"
              + "\\.?(?!\\p{L})(?:,?[ \\t]*(?:Apt|Apartment|Suite|Ste|"
              + "Unit|Floor|Fl|#)\\.?[ \\t]*[\\p{L}\\p{N}-]{1,10})?"
              + "|(?:Close|Crescent|Cres|Mews|Gardens|Gdns|Grove|Row|Walk|Rise|"
              + "Parade|Circle|Cir|Parkway|Pkwy)\\.?(?=[ \\t]*,[ \\t]*\\p{Lu}))");

  static final Pattern ADDRESS_UK_POSTCODE =
      Pattern.compile(NB + "[A-Z]{1,2}\\d[A-Z\\d]?[ \\t]?\\d[A-Z]{2}" + NA);
  static final Pattern ADDRESS_US_ZIP =
      Pattern.compile("(?<=,[ \\t]{0,2})[A-Z]{2}[ \\t]+\\d{5}(?:-\\d{4})?" + NA);

  // ---------- protected label lines (whole line replaced) ----------
  static final String L_GENDER = "gender|sex";
  static final String L_DOB =
      "date[ \\t]*of[ \\t]*birth|birth[ \\t]*date|birthdate|" + "dob|d\\.o\\.b\\.?";
  static final String L_AGE = "age";
  static final String L_PHOTO = "photo(?:graph)?|picture";
  static final String L_MILITARY =
      "military[ \\t]+(?:service|status|obligation)|" + "national[ \\t]+service|draft[ \\t]+status";
  static final String L_MARITAL = "marital[ \\t]+status";
  static final String L_FAMILY =
      "number[ \\t]+of[ \\t]+children|children|dependants|"
          + "dependents"
          + "|spouse(?:"
          + APOS
          + "?s[ \\t]+name)?|father"
          + APOS
          + "?s[ \\t]+name|mother"
          + APOS
          + "?s[ \\t]+name";
  static final String L_BIRTHPLACE = "place[ \\t]+of[ \\t]+birth|birthplace";
  static final String L_NATIONALITY = "nationality|citizenship";
  static final String L_RELIGION =
      "religion|religious[ \\t]+affiliation|" + "political[ \\t]+(?:views?|affiliation)";
  static final String L_HEALTH =
      "health(?:[ \\t]+status)?|disabilit(?:y|ies)|" + "blood[ \\t]+(?:group|type)|height|weight";
  static final String L_CRIMINAL = "criminal[ \\t]+(?:record|convictions?)";
  static final String L_MAIDEN = "maiden[ \\t]+name|n[ée]e";
  static final String L_ID =
      "passport[ \\t]*(?:no|number)?|"
          + "national[ \\t]*id(?:[ \\t]*(?:no|number))?|"
          + "id[ \\t]*(?:no|number)|iban|ssn"
          + "|social[ \\t]+security[ \\t]+(?:no|number)|"
          + "national[ \\t]+insurance(?:[ \\t]+(?:no|number))?|"
          + "ni[ \\t]+number|nino"
          + "|tax[ \\t]*id|driv(?:ing|er"
          + APOS
          + "?s)[ \\t]+licen[cs]e[ \\t]+(?:no|number)";
  static final String L_TABLE =
      "date[ \\t]*of[ \\t]*birth|gender|marital[ \\t]+status|"
          + "military[ \\t]+service|place[ \\t]+of[ \\t]+birth"
          + "|nationality|blood[ \\t]+type";

  static Pattern labelLine(String labels) {
    return Pattern.compile("(?imu)^" + BULLET + "(?:" + labels + ")[ \\t]*:[^\\n]*");
  }

  /** A line of 1..3 table labels without a colon, plus the next non-empty line (the values). */
  static final Pattern TABLE_LABELS =
      Pattern.compile(
          "(?imu)^[ \\t]{0,8}(?:"
              + L_TABLE
              + ")(?:[ \\t]{1,8}(?:/[ \\t]*)?(?:"
              + L_TABLE
              + ")){0,2}[ \\t]*\\n(?:[ \\t]*\\n){0,2}[^\\n]*\\S[^\\n]*");

  static final Pattern MILITARY_STATUS_LINE =
      Pattern.compile(
          "(?imu)^[^\\n]{0,200}?"
              + NB
              + "(?:military[ \\t]+service|national[ \\t]+service|"
              + "conscription)[^\\n]{0,40}?"
              + NB
              + "(?:completed|exempt(?:ed)?|deferred|served|done)"
              + NA
              + "[^\\n]*");
  static final Pattern LICENCE_ISSUE_YEAR =
      Pattern.compile(
          "(?=\\d)(?<=(?:driving[ \\t]+licen[cs]e|driver"
              + APOS
              + "?s[ \\t]+licen[cs]e)[^\\n]{0,60})"
              + NB_NUM
              + "(?:"
              + FULL_DATE
              + "|"
              + YEAR
              + ")"
              + NA_NUM,
          CI);
  static final Pattern GENDERED_ORG =
      Pattern.compile(
          NB
              + "(?:society[ \\t]+of[ \\t]+women[ \\t]+engineers|"
              + "girls[ \\t]+who[ \\t]+code"
              + "|women[ \\t]+who[ \\t]+code|"
              + "women[ \\t]+in[ \\t]+(?:tech(?:nology)?|engineering|"
              + "stem|data|ai)"
              + "|girls"
              + APOS
              + "?[ \\t]+(?:high[ \\t]+)?school|boys"
              + APOS
              + "?[ \\t]+(?:high[ \\t]+)?school|sorority|fraternity)"
              + NA,
          CI);

  // ---------- gendered titles and pronouns (capitalization is the signal: no CASE_INSENSITIVE)
  // ----------
  static final Pattern TITLES_EN =
      Pattern.compile(
          "(?<![\\p{L}\\p{N}_])(?:Mr|Mrs|Miss|Mx|Mister|Madam|"
              + "Madame)\\.?(?=[ \\t]+\\p{Lu})"
              + "|(?<![\\p{L}\\p{N}_])Ms\\.(?=[ \\t]*\\p{Lu})|"
              + "(?<![\\p{L}\\p{N}_])Ms(?=[ \\t]+\\p{Lu}\\p{Ll})");
  static final String PERSON_NAME =
      "(?:\\p{Lu}\\p{Ll}{1,30}(?:-\\p{Lu}\\p{Ll}{1,30})?|" + "\\p{Lu}{2,30}|\\p{Lu}\\.)";
  static final Pattern PERSON_TITLE_BEFORE =
      Pattern.compile(
          "(?<![\\p{L}\\p{N}_])(?:Prof\\.[ \\t]*Dr\\.|Prof\\.|"
              + "Professor"
              + "|Assoc\\.[ \\t]*Prof\\.|Asst\\.[ \\t]*Prof\\.|Dr\\.|"
              + "Mrs\\.?|Mr\\.?|Ms\\.|Miss|Mx\\.?)"
              + "[ \\t]+"
              + PERSON_NAME
              + "(?:[ \\t]+"
              + PERSON_NAME
              + "){0,2}");
  static final String VERB =
      "(is|was|has|does|isn" + APOS + "t|wasn" + APOS + "t|hasn" + APOS + "t|doesn" + APOS + "t)";
  static final Pattern PRONOUN_EN =
      Pattern.compile(
          "(?<![\\p{L}\\p{N}_'\\u2019-])(?:(?:he|she)(?:"
              + APOS
              + "(?:s|d|ll)|[ \\t]+"
              + VERB
              + ")?|himself|herself|him|his|hers|"
              + "her)(?![\\p{L}\\p{N}_-])",
          CI);

  // ---------- name detection (used by CandidateNameDetector, not a leaf) ----------
  static final Pattern LABELED_NAME =
      Pattern.compile(
          "(?imu)^"
              + BULLET
              + "(?:full[ \\t]*name|candidate[ \\t]+name|"
              + "applicant[ \\t]+name"
              + "|name)[ \\t]*:[ \\t]*([^\\n]{2,60})$");
  static final Pattern MAIDEN_VALUE =
      Pattern.compile(
          "(?imu)^"
              + BULLET
              + "(?:"
              + L_MAIDEN
              + ")[ \\t]*:[ \\t]*(\\p{Lu}[\\p{L}-]{1,40})"
              + "(?:[ \\t]+(\\p{Lu}[\\p{L}-]{1,40}))?");
  static final Pattern WORD = Pattern.compile("\\p{L}{1,40}(?:[-'\\u2019]\\p{L}{1,40}){0,3}");
}

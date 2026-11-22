package tr.edu.etu.singleton.ecsp.infrastructure.text;

import tr.edu.etu.singleton.ecsp.kernel.SectionType;

/** Finer heading kinds of the splitter, mapped onto the five FR-01.3 buckets (DEC-EXT-09). Package-private. */
enum SectionKind {
  HEADER(SectionType.CONTACT), // text before the first heading (name, title, contact lines)
  CONTACT(SectionType.CONTACT),
  // birth date, marital/military status, nationality: removed in stage 2 (section 9)
  PERSONAL_DETAILS(SectionType.CONTACT),
  SUMMARY(SectionType.OTHER),
  EXPERIENCE(SectionType.EXPERIENCE),
  EDUCATION(SectionType.EDUCATION),
  SKILLS(SectionType.SKILLS),
  PROJECTS(SectionType.OTHER),
  CERTIFICATIONS(SectionType.EDUCATION), // DEC-EXT-09 (not OTHER)
  LANGUAGES(SectionType.SKILLS), // DEC-EXT-09 (not OTHER)
  AWARDS_ACTIVITIES(SectionType.OTHER),
  REFERENCES(SectionType.OTHER); // referee names: [PERSON] in stage 2 (section 9)

  private final SectionType bucket;

  SectionKind(SectionType bucket) {
    this.bucket = bucket;
  }

  SectionType bucket() {
    return bucket;
  }
}

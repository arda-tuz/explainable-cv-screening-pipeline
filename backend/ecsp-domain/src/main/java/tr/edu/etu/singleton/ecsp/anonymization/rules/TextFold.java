package tr.edu.etu.singleton.ecsp.anonymization.rules;

/**
 * Length-preserving (one char to one char) case and accent fold. Used only for matching and for
 * the input of keyed digests, never for output. Offsets in the folded text equal offsets in the original.
 */
public final class TextFold {

  private TextFold() {}

  public static char fold(char c) {
    return switch (c) {
      case 'I', 'î', 'Î', 'í', 'Í', 'ì', 'Ì', 'ï', 'Ï' -> 'i';
      case 'ç', 'Ç' -> 'c';
      case 'ö', 'Ö', 'ó', 'Ó', 'ò', 'Ò', 'ô', 'Ô', 'õ', 'Õ', 'ø', 'Ø' -> 'o';
      case 'ü', 'Ü', 'û', 'Û', 'ú', 'Ú', 'ù', 'Ù' -> 'u';
      case 'â', 'Â', 'á', 'Á', 'à', 'À', 'ä', 'Ä', 'ã', 'Ã', 'å', 'Å' -> 'a';
      case 'é', 'É', 'è', 'È', 'ê', 'Ê', 'ë', 'Ë' -> 'e';
      case 'ñ', 'Ñ' -> 'n';
      case 'ý', 'Ý', 'ÿ' -> 'y';
      default -> Character.toLowerCase(c);
    };
  }

  public static String fold(CharSequence s) {
    char[] out = new char[s.length()];
    for (int i = 0; i < out.length; i++) out[i] = fold(s.charAt(i));
    return new String(out);
  }
}

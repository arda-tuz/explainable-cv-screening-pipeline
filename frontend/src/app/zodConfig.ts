import { z } from 'zod';
import i18n from '@/i18n';

// Zod 4 probes `new Function` for its JIT object parser; the CSP script-src 'self' blocks eval and Firefox
// reports the probe as a violation even though Zod catches it. Jitless mode skips the probe and the JIT.
// Imported first by main.tsx: object schemas read the flag when they are created.
//
// The generated schemas carry no messages of their own, so the light form checks (R-FE-5) would show Zod's
// developer wording ("Too small: expected string to have >=1 characters"). Every issue gets a plain sentence here.
z.config({
  jitless: true,
  customError: (issue) => {
    if (issue.code === 'invalid_type') return i18n.t('errors.field.required');
    if (issue.code === 'too_small') {
      const min = Number(issue.minimum);
      if (issue.origin === 'string') {
        return min <= 1
          ? i18n.t('errors.field.required')
          : i18n.t('errors.field.tooShort', { min });
      }
      if (issue.origin === 'array') return i18n.t('errors.field.tooFew', { min });
      return i18n.t('errors.field.tooSmall', { min });
    }
    if (issue.code === 'too_big') {
      const max = Number(issue.maximum);
      if (issue.origin === 'string') return i18n.t('errors.field.tooLong', { max });
      if (issue.origin === 'array') return i18n.t('errors.field.tooMany', { max });
      return i18n.t('errors.field.tooBig', { max });
    }
    return i18n.t('errors.field.invalid');
  },
});

import { z } from 'zod';

// Zod 4 probes `new Function` for its JIT object parser; the CSP script-src 'self' blocks eval and Firefox
// reports the probe as a violation even though Zod catches it. Jitless mode skips the probe and the JIT.
// Imported first by main.tsx: object schemas read the flag when they are created.
z.config({ jitless: true });

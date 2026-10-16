import { defineConfig } from 'orval';

export default defineConfig({
  ecsp: {
    input: { target: './openapi/openapi.json' },
    output: {
      mode: 'single',
      target: './src/api/generated/client/ecsp.ts',
      schemas: './src/api/generated/client/model',
      client: 'react-query',
      httpClient: 'fetch',
      clean: true,
      override: {
        mutator: { path: './src/api/http.ts', name: 'httpFetch' },
        fetch: { includeHttpResponseReturnType: false },
        query: { useQuery: true, useMutation: true, signal: true },
      },
    },
  },
  ecspZod: {
    input: { target: './openapi/openapi.json' },
    output: {
      mode: 'single',
      client: 'zod',
      target: './src/api/generated/zod/ecsp.zod.ts',
      clean: true,
      override: { zod: { generate: { body: true, param: false, query: false, header: false, response: false } } },
    },
  },
});

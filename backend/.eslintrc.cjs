/**
 * ESLint config for the backend.
 *
 * CJS (not ESM) because package.json sets "type": "module" — eslint 8 reads
 * .eslintrc.* through require(), and a .js file would be parsed as ESM.
 */
module.exports = {
  root: true,
  env: {
    node: true,
    es2022: true,
  },
  parser: '@typescript-eslint/parser',
  parserOptions: {
    ecmaVersion: 2022,
    sourceType: 'module',
  },
  plugins: ['@typescript-eslint'],
  extends: ['eslint:recommended', 'plugin:@typescript-eslint/recommended'],
  ignorePatterns: ['dist/', 'node_modules/', '.tooling/'],
  rules: {
    // The codebase leans on type-only imports and `import type` discipline
    // (verbatimModuleSyntax), so this stays on.
    '@typescript-eslint/no-unused-vars': [
      'error',
      { argsIgnorePattern: '^_', varsIgnorePattern: '^_' },
    ],
    // Non-null assertions are used sparingly where a DB constraint or an
    // upstream validation already guarantees presence.
    '@typescript-eslint/no-non-null-assertion': 'off',
    // Empty interfaces / `any` are both flagged; `any` shows up in Drizzle
    // and Fastify generics we don't control.
    '@typescript-eslint/no-explicit-any': 'warn',
    'no-console': ['error', { allow: ['warn', 'error'] }],
  },
  overrides: [
    {
      files: ['test/**/*.ts'],
      env: { node: true },
      rules: {
        '@typescript-eslint/no-explicit-any': 'off',
      },
    },
  ],
};
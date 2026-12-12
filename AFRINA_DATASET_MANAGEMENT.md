# AFRINA Dataset Management

## Policies & Safeguards
1. **Explicit Owner Authorization**: Customer content is never added to training corpora without explicit consent and authorization flags.
2. **Sensitive Data Redaction**: Automatic scans remove PII and credential patterns.
3. **Reproducible Splits**: Preserves 80% train, 10% validation, and 10% test splits with immutable version hashes.

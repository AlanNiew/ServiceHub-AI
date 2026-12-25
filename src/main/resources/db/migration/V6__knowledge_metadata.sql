-- V6: policy document metadata (version / validity window / classification).
ALTER TABLE kb_document ADD COLUMN version VARCHAR(32) NULL;
ALTER TABLE kb_document ADD COLUMN effective_at TIMESTAMP NULL;
ALTER TABLE kb_document ADD COLUMN expires_at TIMESTAMP NULL;
ALTER TABLE kb_document ADD COLUMN doc_type VARCHAR(32) NULL;

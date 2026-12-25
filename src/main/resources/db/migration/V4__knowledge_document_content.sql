-- =====================================================================
-- V4: keep the original parsed text of a knowledge document so chunks can
-- be rebuilt (re-chunked and re-embedded) without re-uploading the file.
-- =====================================================================

ALTER TABLE kb_document ADD COLUMN content TEXT NULL;

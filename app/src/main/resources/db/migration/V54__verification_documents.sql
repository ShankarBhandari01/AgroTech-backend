-- Verification documents: a NIN slip, a land title, a proof of address, uploaded through the same
-- pipeline as a photograph.
--
-- One column, not a table. A document IS an uploaded file — it is staged, promoted, swept, served
-- and fingerprinted by exactly the machinery uploaded_media already runs, and V53 already attributes
-- a file to the person it belongs to. A documents table would duplicate every one of those
-- behaviours to hold one extra field.
--
-- No CHECK constraint on the value, unlike the fixed vocabularies V47 pins down. Those come from a
-- published framework and change when it does; the accepted forms of ID grow whenever a market
-- accepts another one, and a migration per accepted document is a tax with no payer. DocumentType
-- validates on the way in, and a value it no longer knows reads back as null rather than as a
-- constraint violation nobody can deploy past.
--
-- The exact-duplicate check from V53 applies to documents unchanged, and matters more here than it
-- does for photographs: two farmers whose farms look alike is a coincidence, two farmers sharing a
-- NIN slip is not. The perceptual hash is deliberately NOT computed for documents — every NIN slip
-- has the same layout, so near-duplicate would fire on all of them.

ALTER TABLE uploaded_media
    ADD COLUMN IF NOT EXISTS document_type TEXT;

-- "Every verification document belonging to this person", for the reviewer's screen. Partial, so
-- the photographs — which are the overwhelming majority of rows — stay out of it.
CREATE INDEX IF NOT EXISTS idx_uploaded_media_documents
    ON uploaded_media (entity_id, document_type)
    WHERE kind = 'VERIFICATION_DOCUMENT';

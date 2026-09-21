-- Photo authenticity: fingerprints, full EXIF, and the entity a photo ended up on.
--
-- The threat is an agent registering farmers from their desk — the same photograph reused across
-- several people, or a record fabricated with no photograph of anyone. V19 already extracts EXIF
-- GPS server-side from the original bytes and calls it authoritative, which is the right half of
-- the answer. It is missing the other half: nothing identifies the IMAGE, so the byte-identical
-- file uploaded fifty times produces fifty unrelated rows, and nothing records which farmer a photo
-- was finally attached to, so "the same photo on two different farmers" is inexpressible.
--
-- Two fingerprints, because they fail differently. sha256 catches the exact reupload and cannot be
-- fooled; it is also defeated by a single re-save. phash (a 64-bit difference hash) survives
-- recompression, resizing and mild cropping, and is compared by Hamming distance rather than
-- equality — which is why it gets no useful index and the lookup scans (see the Kotlin).
--
-- entity_id is the PERSON, for both kinds of photo (entity_type 'user'). A farm photo is attributed
-- to the farmer, not the plot: a photo shared between two of one farmer's own fields is untidy,
-- while the same photo on two farmers is the fraud, so the person is the unit it is scoped by.

ALTER TABLE uploaded_media
    -- Raw digest, not hex: 32 bytes instead of 64 characters, and equality on bytea is what the
    -- index wants anyway.
    ADD COLUMN IF NOT EXISTS sha256                  BYTEA,
    -- Signed on purpose. A 64-bit hash does not fit an unsigned column Postgres does not have, and
    -- Hamming distance is computed on the bits, which do not care about the sign.
    ADD COLUMN IF NOT EXISTS phash                   BIGINT,
    -- Every EXIF tag worth keeping, as read at upload. Stored rather than re-derived so a later
    -- rule never has to re-open the bytes — and so a rule can be added retroactively.
    ADD COLUMN IF NOT EXISTS exif                    JSONB,
    ADD COLUMN IF NOT EXISTS entity_type             TEXT,
    ADD COLUMN IF NOT EXISTS entity_id               UUID,
    ADD COLUMN IF NOT EXISTS authenticity            TEXT,
    -- The reason codes behind the verdict. A bare SUSPECT tells a reviewer to distrust a photo
    -- without telling them what to look at, which is how a flag gets ignored.
    ADD COLUMN IF NOT EXISTS authenticity_reasons    JSONB,
    ADD COLUMN IF NOT EXISTS authenticity_checked_at TIMESTAMP;

ALTER TABLE uploaded_media
    DROP CONSTRAINT IF EXISTS uploaded_media_authenticity_check;

ALTER TABLE uploaded_media
    ADD CONSTRAINT uploaded_media_authenticity_check
    CHECK (authenticity IS NULL OR authenticity IN ('CLEAN', 'UNKNOWN', 'SUSPECT'));

-- The exact-duplicate lookup, and the only one of the two that an index can actually serve.
-- Partial: staged rows are not yet anybody's, and a row with no digest predates the backfill.
CREATE INDEX IF NOT EXISTS idx_uploaded_media_sha256
    ON uploaded_media (tenant_id, sha256)
    WHERE promoted AND sha256 IS NOT NULL;

-- The near-duplicate scan cannot be indexed by value — Hamming distance is not a range on the
-- stored number, and two images one bit apart sort nowhere near each other. This narrows the scan
-- to the rows that can possibly match instead.
CREATE INDEX IF NOT EXISTS idx_uploaded_media_phash_scan
    ON uploaded_media (tenant_id)
    WHERE promoted AND phash IS NOT NULL;

-- "Every photo of this farmer", for the reviewer surface and for excluding a farmer's own photos
-- from their own duplicate check.
CREATE INDEX IF NOT EXISTS idx_uploaded_media_entity
    ON uploaded_media (entity_type, entity_id)
    WHERE entity_id IS NOT NULL;

-- The backfill's work list: promoted rows that predate fingerprinting. Empties itself as the job
-- runs, and the index goes with it once every row is stamped.
CREATE INDEX IF NOT EXISTS idx_uploaded_media_unfingerprinted
    ON uploaded_media (created_at)
    WHERE promoted AND sha256 IS NULL;

-- No backfill of entity_id here, deliberately. V19 recorded no link between a promoted file and
-- what adopted it, and the reverse lookup is per-feature guesswork — users.profile_picture and
-- farms.farm_photo hold the key as free text, alongside legacy rows holding a URL instead. The
-- fingerprint backfill (PhotoFingerprintBackfillJob) fills sha256/phash for historical rows, which
-- is what makes them comparable; their entity_id stays null and they act as unattributed prior art:
-- a new upload matching one is still flagged, it simply cannot name the farmer it came from.

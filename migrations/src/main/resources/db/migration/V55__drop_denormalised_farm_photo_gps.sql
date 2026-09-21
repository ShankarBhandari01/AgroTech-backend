-- farms.photo_lat / photo_lng were a copy of the photo's EXIF GPS, and uploaded_media already holds
-- that against the same key farms.farm_photo stores. Two rows, one fact, no constraint keeping them
-- in step: re-running the fingerprint backfill or correcting an EXIF read updated uploaded_media and
-- left the farms copy saying whatever it said in the first place.
--
-- farm_photo stays and is the reference. Reads join uploaded_media on storage_key, so the API keeps
-- returning photoLat/photoLng exactly as before — this changes where the number comes from, not the
-- contract, so no client changes.
--
-- photo_verified deliberately SURVIVES. It is not a copy of anything: it is the result of testing
-- the photo's GPS against the boundary AS DRAWN AT CAPTURE (GeoUtils.pointInPolygon, see
-- FarmServiceImpl.resolvePhotoVerification). Deriving it on read would test against the CURRENT
-- boundary, so editing a plot would silently rewrite what a past check concluded. Same reasoning
-- V52 gives for copying submitted_by rather than joining created_by: a recorded judgement is
-- evidence, and evidence does not get recomputed.
ALTER TABLE farms DROP COLUMN IF EXISTS photo_lat;
ALTER TABLE farms DROP COLUMN IF EXISTS photo_lng;

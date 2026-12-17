-- Existing installations only. Back up and pause uploads before changing the schema.
-- Works both before and after the previous consent migration. No historical opt-out becomes eligible.
BEGIN;
SET LOCAL lock_timeout = '5s';
ALTER TABLE public.upload_batches
    ADD COLUMN IF NOT EXISTS free_tier_consent boolean NOT NULL DEFAULT false,
    ADD COLUMN IF NOT EXISTS free_tier_consent_at timestamp without time zone,
    ADD COLUMN IF NOT EXISTS automatic_extraction boolean NOT NULL DEFAULT false;

UPDATE public.upload_batches SET automatic_extraction = true
WHERE free_tier_consent AND NOT automatic_extraction;

DO $migration$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid = 'public.upload_batches'::regclass
                   AND conname = 'ck_upload_batches_free_tier_consent') THEN
        ALTER TABLE public.upload_batches ADD CONSTRAINT ck_upload_batches_free_tier_consent
            CHECK (free_tier_consent = (free_tier_consent_at IS NOT NULL));
    END IF;
END
$migration$;
COMMIT;

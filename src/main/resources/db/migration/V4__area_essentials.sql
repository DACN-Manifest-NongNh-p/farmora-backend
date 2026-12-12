-- A production area is verified on what proves it: where it is, how big, how the land is held, what grows
-- there and how. The crop calendar (season, planting and harvest dates) and the expected yield belong to
-- production planning and are no longer asked at verification.

ALTER TABLE production_area_crop
    ALTER COLUMN season DROP NOT NULL,
    ALTER COLUMN planting_date DROP NOT NULL,
    ALTER COLUMN harvest_date DROP NOT NULL,
    ALTER COLUMN expected_yield_kg DROP NOT NULL;

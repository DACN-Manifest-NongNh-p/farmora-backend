-- Documents are declared as typed fields instead of uploaded files: what each document says (number,
-- issuer, dates…) is entered as text and the coordinator checks it. The file columns stay for files
-- stored earlier; a document row now holds either a file or its declared details.

ALTER TABLE verification_document
    ALTER COLUMN file_name DROP NOT NULL,
    ALTER COLUMN file_url DROP NOT NULL,
    ALTER COLUMN content_type DROP NOT NULL,
    ALTER COLUMN size_bytes DROP NOT NULL,
    ADD COLUMN details JSONB,
    ADD CONSTRAINT verification_document_content_check CHECK (file_url IS NOT NULL OR details IS NOT NULL);

ALTER TABLE buyer_verification_document
    ALTER COLUMN file_name DROP NOT NULL,
    ALTER COLUMN file_url DROP NOT NULL,
    ALTER COLUMN content_type DROP NOT NULL,
    ALTER COLUMN size_bytes DROP NOT NULL,
    ADD COLUMN details JSONB,
    ADD CONSTRAINT buyer_verification_document_content_check CHECK (file_url IS NOT NULL OR details IS NOT NULL);

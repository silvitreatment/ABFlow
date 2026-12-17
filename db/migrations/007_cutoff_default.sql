CREATE TABLE partner_settings.cutoff_npv_default (
    singleton BOOLEAN PRIMARY KEY DEFAULT true CHECK (singleton),
    cutoff_npv INTEGER NOT NULL
);
INSERT INTO partner_settings.cutoff_npv_default (cutoff_npv) VALUES (0);

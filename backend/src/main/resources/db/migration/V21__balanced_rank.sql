ALTER TABLE recommendation_candidate ADD COLUMN balanced_rank INTEGER CHECK (balanced_rank BETWEEN 1 AND 5);

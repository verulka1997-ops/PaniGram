-- Remove the demo starter gift so every user obtains gifts manually from the PaniGram shop.
-- Idempotent: safe to apply on every deployment.
DELETE FROM gift_instances WHERE creation_operation_id LIKE 'sexxy-starter-gift:%';

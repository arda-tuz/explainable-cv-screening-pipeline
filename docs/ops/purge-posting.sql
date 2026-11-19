-- docs/ops/purge-posting.sql - run ONLY while ECSP is stopped (H2 file mode allows one process).
-- Copy this file, put the posting id into the next line, run it with H2 RunScript (commands below).
SET @POSTING_ID = 0;
SET AUTOCOMMIT FALSE;
-- Log rows have no foreign key (DEC-DB-05): delete them explicitly, before their applications disappear.
DELETE FROM llm_request_log WHERE application_id IN (SELECT id FROM application WHERE posting_id = @POSTING_ID);
-- Cascades: posting_requirement, screening_job (-> screening_job_item), application (-> screening_run (-> run_entry,
-- candidate_profile), profile_snapshot, stage_record, screening_job_item); application.official_run_id is SET NULL first.
DELETE FROM job_posting WHERE id = @POSTING_ID;
-- Content-addressed cache rows carry no application link (DEC-DB-11): clear the whole cache (cost, not correctness).
-- Consequence: re-running other postings calls the LLM again once.
DELETE FROM llm_response_cache;
COMMIT;
SELECT COUNT(*) AS remaining_applications FROM application WHERE posting_id = @POSTING_ID;   -- expect 0

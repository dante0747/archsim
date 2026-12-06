-- What upgrading a run's design to the current schema changed (ADR-0139). A run stores its design
-- upgraded, so the worker that simulates it can no longer tell; the API keeps the changes here when
-- it queues the run, and the worker notes them in the report. NULL when the upgrade changed nothing,
-- and for every run queued before.
ALTER TABLE simulation_runs ADD COLUMN upgrades JSONB;

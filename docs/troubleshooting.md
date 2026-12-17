# Troubleshooting by failed stage

Read the report under integration-tests/target/eventguard and the corresponding Failsafe result. Save both before a clean build. For the class setup, manual comparison, propagation matrix and direct lost-original test use Failsafe XML. These do not all produce scenario JSON.

|Symptom|Check first|
|---|---|
|No report|Verify JDK 21, Docker, image pulls, gateway reachability and Maven module order. Run from the root to package the test jars.|
|STARTING|Check diagnostics for EVENTGUARD_UNSUPPORTED. Validate the actual listener group, topic, transaction manager and factory overrides. Keep the Boot startup log enabled.|
|CHECKPOINT_UNREACHED|Inspect which listener ran and whether its transaction completed. Confirm the expected source, profile, role, UUID key, offset, boundary and gateway. A stale token or wrong source must never open a barrier.|
|BEFORE_KILL or AFTER_KILL|Compare SQL visibility and group position to the relevant matrix row. A false witness invalidates the run. It differs from a final business violation.|
|FAULT_NOT_EXECUTED|Check the ownership label, original container identity, exit code and OOM evidence. For blocked crashes the deadline runs from publication through confirmed death and is 45 seconds. Check slow SQL witnesses and Docker latency. Never replace an unavailable target with an arbitrary process.|
|RESTART_FAILED|Verify the new JVM reached readiness, the jar was available and shared services stayed up. Check resource limits.|
|FIRST_PROGRESS or RECOVERING|Check whether the hook was meant to release. Verify group identity, assignment and effective acknowledgement strategy. A correct balance alone is insufficient.|
|SECOND_DELIVERY|Check offset one, original key for duplicate or fresh key for the probe. A replay of offset zero invalidates the probe.|
|INVARIANT_VIOLATION|Inspect checks and actual. The negative controls deliberately violate specific assertions. Other violations require domain investigation.|
|CLEANING|Treat the run as failed. Inspect only the labelled containers for this trial, Docker availability and the Testcontainers resource reaper.|

The full report validator expects sixteen results. Use it after a full clean build. The quick start and stress profile intentionally have different report sets. Keep synthetic snapshots and nonsecret labels. Redact infrastructure logs before sharing.

def killed:
  .evidence.death.stopped == true and .evidence.death.oomKilled == false and
  .evidence.death.exit == 137 and (.evidence.death.instance | length > 0) and
  .evidence.checkpoint.instance == .evidence.death.instance and
  .evidence.beforeKill != null and .evidence.beforeKill == .evidence.afterKill and
  (.offsets | has("beforeKill") and has("afterKill"));

def identifiable:
  (.instance | type == "string" and length > 0) and
  (.attempt | type == "string" and length > 0) and
  (.observed | type == "string" and length > 0);

def initial:
  (.evidence.checkpoint | identifiable) and (
  (.evidence.checkpoint.record | split("/")) as $r |
  ($r | length == 4) and $r[0] == .scenario and $r[1:3] == ["0","0"] and ($r[3] | length > 0));

def unadvanced:
  (.offsets.beforeKill == null or .offsets.beforeKill == 0) and
  (.offsets.afterKill == null or .offsets.afterKill == 0);

def replay:
  (.evidence.replay | identifiable) and .evidence.secondDelivery == null and
  .evidence.checkpoint.instance != .evidence.replay.instance and
  .evidence.checkpoint.record == .evidence.replay.record and
  .evidence.checkpoint.attempt != .evidence.replay.attempt;

def nextRecord:
  (.evidence.secondDelivery.record | split("/")) as $r |
  (.evidence.secondDelivery | identifiable) and ($r | length == 4) and
  .evidence.replay == null and .offsets.first == 1 and .offsets.recovered == 2 and
  $r[0] == .scenario and $r[1:3] == ["0","1"] and ($r[3] | length > 0) and
  .evidence.checkpoint.attempt != .evidence.secondDelivery.attempt and
  (if .mode == "OFFSET" then killed and
     .evidence.experiment == "AFTER_OFFSET" and
     .offsets.beforeKill == 1 and .offsets.afterKill == 1 and
     .evidence.checkpoint.instance != .evidence.secondDelivery.instance and
     $r[3] != (.evidence.checkpoint.record | split("/")[3])
   else .evidence.experiment == "DUPLICATE" and
     .evidence.death == null and .offsets.beforeDuplicate == 1 and
     .evidence.checkpoint.instance == .evidence.secondDelivery.instance and
     $r[3] == (.evidence.checkpoint.record | split("/")[3]) end);

def confirmed:
  initial and .timeline.COMPLETE != null and (.evidence.checks | type == "object" and length > 0 and all(.[]; type == "boolean")) and
  (if (.mode == "OFFSET" or (.mode | startswith("DUP_"))) then nextRecord
   else killed and unadvanced and replay and .offsets.recovered == 1 and
     (if .mode == "PENDING" then .evidence.experiment == "BEFORE_COMMIT" and
        .evidence.beforeKill == {"awards":0,"total":0}
      else .evidence.experiment == "AFTER_COMMIT" end) end);

length == 16 and (map(.scenario) | unique | length == 16) and
all(.[]; .evidence.cleanupFailure == null and .result == .evidence.result) and
(map([.mode,.result]) | sort == ([
  ["AUTO","PASSED"],["AUTO_UNSAFE","INVARIANT_VIOLATION"],
  ["BAD_CONFIG","INFRASTRUCTURE_FAILURE"],["BAD_WITNESS","INFRASTRUCTURE_FAILURE"],
  ["DUP_SAFE","PASSED"],["DUP_UNSAFE","INVARIANT_VIOLATION"],
  ["IDEMPOTENT","PASSED"],["INVALID_INPUT","CHECKPOINT_UNREACHED"],
  ["INVENTORY","PASSED"],["NO_PROGRESS","RECOVERY_TIMEOUT"],
  ["OFFSET","PASSED"],["PENDING","PASSED"],
  ["REFERENCE","PASSED"],["REFERENCE_UNSAFE","INVARIANT_VIOLATION"],
  ["RESTART_FAIL","RESTART_FAILED"],["UNSAFE","INVARIANT_VIOLATION"]
] | sort)) and
all(.[]; if (.mode | startswith("AUTO")) then
    .observation == "SPRING" and ([.diagnostics[] | select(startswith("EVENTGUARD_COMPATIBLE"))] | length == 2)
  elif (.mode | startswith("REFERENCE")) then .observation == "EXPLICIT" and .diagnostics == []
  elif .mode == "BAD_CONFIG" then any(.diagnostics[]; contains("disable enable.auto.commit"))
  else true end) and
all(.[]; if .result == "PASSED" then confirmed and (.evidence.checks | all)
  elif .result == "INVARIANT_VIOLATION" then confirmed and (.evidence.checks | all | not)
  else .timeline.FAILED != null and (.evidence.checks | length == 0) and
    (if .mode == "RESTART_FAIL" then initial and killed and unadvanced and .evidence.replay == null
     elif .mode == "NO_PROGRESS" then initial and killed and unadvanced and replay and .offsets.recovered == null
     else .evidence.death == null end)
  end)

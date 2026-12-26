envelope_version=1
sender_type=orchestrator
sender_id=pm-mcp-core-kit
epic=pm-mcp-core-closure
kind=finding
created=2026-12-25T21:43:12Z

# Three places say the codec keeps an undeclared member of `machine-config.json`; PLAN-CL-109 makes that false

Found on 2026-12-25 by the reading of the landing of PLAN-KIT-17 (#1255, `4ad005890`). It concerns PLAN-CL-109 deliverable 6, whose branch refuses an undeclared top-level member in `MachineConfigurationCodec` (`3031e1d7e`) and has merged `4ad005890` already.

- **What PLAN-KIT-17 wrote**: a second reader of the file, `MachineQualification` of `pm-workflow`, tolerates such a member "as the codec of `pm-runtime` keeps it". It stands in `MachineQualification.java:53` (Javadoc), `pm-workflow/doc/developer/workflow-model.adoc:148-150` and ADR `pm-workflow/doc/adr/workflow-model/006-the-machine-qualification-block-is-read-whole-and-other-members-are-tolerated.adoc:28-31,46-48`.
- **Effect once deliverable 6 is merged**: the reason is false, and the specification (`domain-extensions/06-configuration.adoc:171-175`: closed schema, else "the file invalid") is met by one reader and not by the other. At the branch head `43d902e81` none of the three places is changed.
- **Smallest correction**: the three texts say that the codec refuses the member and that this class leaves the refusal to it. Whether the class refuses it as well is for the plan to decide.
- **Also open, before and after**: a misspelled member inside `project_defaults` (`qualificaton`) is copied through unread by the codec and ignored by the class, so the levels fall back to 80 and 5 in silence.
- By reading only, not run. If the plan is too far along, the correction can go to a leftover plan; the kit epic keeps a Watch on it.

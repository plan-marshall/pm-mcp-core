#!__PYTHON__
import os
import sys

ARGS_FILE = __ARGS_FILE__
args = sys.argv[1:]
with open(ARGS_FILE, "a", encoding="utf-8") as log:
    log.write("LAUNCH\n")
    for argument in args:
        log.write(argument + "\n")
    log.flush()
    os.fsync(log.fileno())
index = 0
while index < len(args):
    argument = args[index]
    if argument == "--listed-read":
        index += 1
    elif argument in ("--write", "--read", "--read-only", "--deny-read", "--socket"):
        index += 2
    elif argument == "--":
        index += 1
        break
    else:
        sys.stderr.write("pm-exec: usage error\n")
        sys.exit(64)
target = args[index:]
if not target or not os.path.isabs(target[0]):
    sys.exit(64)
os.setsid()
os.execv(target[0], target)

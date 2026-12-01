# Evaluation set

A regression suite that runs real tasks on a phone over adb and checks the results automatically,
so changes to the agent loop, prompts or tools (and different models) can be compared by pass rate,
steps, model requests, tokens and time.

- `tasks.toml`: 29 tasks: lookups, settings changes, apps, a question that needs no phone, a task
  that needs a reply from the user, two tasks that can't be done, and one for the shell tool.
  Every task only reads, or puts back what it changed.
- `run_eval.py`: the runner (Python 3.11+, adb on the PATH).
- `results/<tag>/`: one folder per run (not committed): `results.jsonl`, `summary.md`, `meta.json`
  and each task's full result (`<task>-<time>.json`, with the agent's log and chat events). The logs
  name the phone's SSH computers unless the run used `--bare`, so keep them to yourself.

## Running

The phone needs a TapNeko build that has the eval receiver, with the accessibility service on and an
API key saved for the provider you use. Unlock the phone and leave it alone while the run goes on.

```bash
python3 eval/run_eval.py list
python3 eval/run_eval.py run --serial <adb serial>
python3 eval/run_eval.py run --serial <adb serial> --only android_version,dark_on
python3 eval/run_eval.py run --serial <adb serial> --cat setting --repeat 3
python3 eval/run_eval.py run --serial <adb serial> --provider grok --model grok-4.7 --effort low --tag grok-low
python3 eval/run_eval.py run --serial <adb serial> --compare eval/results/grok-low
python3 eval/run_eval.py report eval/results/<tag> --compare eval/results/<older tag>
```

Options of `run`:

| Option | Meaning |
| --- | --- |
| `--serial` | Required; the runner never picks a phone by itself |
| `--only`, `--cat`, `--skip-tag` | Choose tasks (e.g. `--skip-tag traces` skips the one that leaves a browser tab) |
| `--repeat N` | Run each task N times (results show passes per task, e.g. 2/3) |
| `--retries N`, `--retry-wait S` | When the model API fails (HTTP 503 and the like) the task counts as an error, not a failure, and is run again up to N times (default 2) after S seconds (default 30) |
| `--provider`, `--model`, `--effort` | Override the saved settings for this run only; nothing in the app's settings changes. With another provider the app uses that provider's saved profile (address and key) |
| `--background` | Run on the background virtual screen |
| `--no-screenshot` | Text-only observations |
| `--bare` | Leave out the phone's skills and SSH computers, so results don't depend on that phone's setup |
| `--approval` | `auto` (default), `full` or `ask`. Requests that would go to the user are denied: nobody is watching |
| `--max-steps`, `--timeout` | Override every task's limits |

Ctrl+C stops after the current task; a second Ctrl+C stops the task at once. Teardowns still run.
`run_eval.py stop --serial …` stops a running eval task; `clean` deletes the phone's eval files.

To see why the agent can't find or tap something, open that screen and dump what TapNeko reads there:
the element list the model gets and the raw accessibility tree (every node with its flags and actions).
Don't use `uiautomator dump` for this: it disconnects TapNeko's accessibility service.

```bash
adb shell am broadcast -n com.local.phoneagent/.EvalReceiver -a com.local.phoneagent.EVAL_SCREEN
adb shell cat /sdcard/Android/data/com.local.phoneagent/files/eval/screen.txt
```

Before it starts, the runner asks the app whether a task is running and refuses to touch the phone if
the user's own task is. Each task starts from the home screen.

Some phones (vivo's OriginOS) accept `settings put` from adb but keep their own value, so a task could
neither be set up nor put back. The runner checks this before the run and then skips every task whose
setup or teardown uses `settings put`; it also reads back each such command, skipping a task whose setup
didn't take and reporting a teardown that didn't as TEARDOWN FAILED.

## How it works

The runner sends `am broadcast` to `.EvalReceiver` (`Eval.kt`). The receiver needs
`android.permission.DUMP`, which the adb shell has and ordinary apps don't. It starts the task with
the saved settings plus the overrides, as a conversation kept apart from the user's chats
(`files/eval-conversations`), and the result goes to
`Android/data/com.local.phoneagent/files/eval/<id>.json` when the task ends: status, how it ended,
the result message, steps, requests, token usage, time, questions asked, approvals requested, the
action list, the log and the chat events. Questions the agent asks are answered from the task's
`replies`; with none left the agent is told the user isn't available.

## Writing tasks

```toml
[[task]]
id = "set_timeout_2min"          # unique
cat = "setting"                  # category for the per-category pass rate
task = "把屏幕超时时间改成 2 分钟。"  # what the user would type
save = { v = "settings get system screen_off_timeout" }   # remember values before the task
setup = ["settings put system screen_off_timeout 30000"]  # adb shell commands; {v} is a saved value
state_cmd = "settings get system screen_off_timeout"      # run after the task …
state = '^120000$'                                        # … and must match (regex or lambda → bool)
teardown = ["settings put system screen_off_timeout {v}"] # always runs, also after errors
```

Checks (all that are given must pass):

| Key | Check |
| --- | --- |
| `expect` | `success` (default): the agent finished with success. `fail`: it must report failure. `any`: either, as long as it ended by itself |
| `answer_cmd` | adb command whose output (read before the task) must appear in the result message. `answer` can be a lambda that turns the output into a regex |
| `answer` | Regex the result message must match (case-insensitive) |
| `answer_not` | Regex (or lambda) the message must not match |
| `number_cmd`, `tolerance` | The message must contain a number within ±tolerance of the command's first number |
| `state_cmd`, `state` | See above; `{name}` in `state` is a saved value |
| `actions` | Regex some action of the run must match, e.g. that it really used the calculator |
| `replies`, `min_asks`, `max_asks` | Canned replies to ask_user; how many questions are expected (max defaults to the number of replies) |
| `max_requests` | Most model requests allowed |
| `requires` | adb command that must succeed with output, else the task is skipped |
| `shell` | Allow the Shizuku shell tool (default false: tasks test the UI) |
| `timeout`, `max_steps`, `tags` | Limits; tags for `--skip-tag` |

A string that starts with `lambda` is Python, called with the command output. It can use `re`,
`datetime` and the helpers in `run_eval.py`: `num_re`, `date_re` (2026-10-05 in Chinese and English
forms), `tz_re`, `duration_re` (milliseconds as 秒/分钟/min/hour) and `app_re` (package → app name).
Any approval request that reaches "the user" counts as a failure, as does an unexpected question.
Results are pass, fail, skip (`requires` not met) or error (the runner, adb or the model API failed);
the pass rate counts only pass and fail.

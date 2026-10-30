"""Bounded subprocesses for native validation; timeouts stop the whole child process group."""
import json
import os
from pathlib import Path
import signal
import subprocess
import time


def run_command(args, *, cwd, timeout_s, phase, capture=False, record_path=None, grace_s=2):
    if timeout_s <= 0 or grace_s <= 0:
        raise ValueError('Command deadlines must be positive')
    argv = [str(value) for value in args]
    started = time.monotonic()
    print(f'[native-check] START {phase}; deadline={timeout_s:g}s', flush=True)
    process = subprocess.Popen(argv, cwd=cwd, start_new_session=os.name == 'posix',
                               stdout=subprocess.PIPE if capture else None,
                               stderr=subprocess.PIPE if capture else None, text=True)
    timed_out = False

    def stop(sig):
        try:
            if os.name == 'posix':
                os.killpg(process.pid, sig)
            elif sig == signal.SIGTERM:
                process.terminate()
            else:
                process.kill()
        except ProcessLookupError:
            pass

    try:
        try:
            stdout, stderr = process.communicate(timeout=timeout_s)
        except subprocess.TimeoutExpired:
            timed_out = True
            stop(signal.SIGTERM)
            try:
                process.communicate(timeout=grace_s)
            except subprocess.TimeoutExpired:
                stop(signal.SIGKILL)
                # Never replace one indefinite wait with another during cleanup.
                process.communicate(timeout=grace_s)
            raise subprocess.TimeoutExpired(argv, timeout_s)
        result = subprocess.CompletedProcess(argv, process.returncode, stdout, stderr)
        result.check_returncode()
        return result
    except BaseException:
        # Interrupted validation must not leave a JVM/compiler running after its controller exits.
        if not timed_out:
            stop(signal.SIGTERM)
            try:
                process.communicate(timeout=grace_s)
            except subprocess.TimeoutExpired:
                stop(signal.SIGKILL)
                process.communicate(timeout=grace_s)
        raise
    finally:
        elapsed = round(time.monotonic() - started, 3)
        status = 'TIMEOUT' if timed_out else 'PASS' if process.returncode == 0 else 'FAIL'
        print(f'[native-check] {status} {phase}; elapsed={elapsed}s; exit={process.returncode}', flush=True)
        if record_path is not None:
            target = Path(record_path)
            target.parent.mkdir(parents=True, exist_ok=True)
            with target.open('a', encoding='utf-8') as stream:
                stream.write(json.dumps({'phase': phase, 'timeout_seconds': timeout_s,
                                         'elapsed_seconds': elapsed, 'status': status,
                                         'returncode': process.returncode}) + '\n')

import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile
import time
import unittest

from tools.bounded_process import run_command


class BoundedProcessTest(unittest.TestCase):
    def test_success_capture_and_record(self):
        with tempfile.TemporaryDirectory() as directory:
            record = Path(directory) / 'commands.jsonl'
            result = run_command([sys.executable, '-c', 'print("PCM OK")'], cwd=directory,
                                 timeout_s=3, phase='success', capture=True, record_path=record)
            self.assertEqual('PCM OK\n', result.stdout)
            self.assertEqual('PASS', json.loads(record.read_text())['status'])

    def test_nonzero_is_failure_not_success(self):
        with self.assertRaises(subprocess.CalledProcessError):
            run_command([sys.executable, '-c', 'raise SystemExit(7)'], cwd='.',
                        timeout_s=3, phase='failure', capture=True)

    def test_timeout_records_failure_and_returns_promptly(self):
        with tempfile.TemporaryDirectory() as directory:
            record = Path(directory) / 'commands.jsonl'
            start = time.monotonic()
            with self.assertRaises(subprocess.TimeoutExpired):
                run_command([sys.executable, '-c', 'import time; time.sleep(60)'], cwd=directory,
                            timeout_s=.15, grace_s=.2, phase='timeout', capture=True, record_path=record)
            self.assertLess(time.monotonic() - start, 3)
            self.assertEqual('TIMEOUT', json.loads(record.read_text())['status'])

    @unittest.skipUnless(os.name == 'posix', 'POSIX process group validation')
    def test_timeout_stops_descendant_that_ignores_term(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            child = 'import pathlib,signal,time; signal.signal(signal.SIGTERM,signal.SIG_IGN); p=pathlib.Path("heartbeat");\nwhile True: p.write_text(str(time.monotonic())); time.sleep(.02)'
            parent = 'import subprocess,sys,time; subprocess.Popen([sys.executable,"-c",sys.argv[1]]); time.sleep(60)'
            with self.assertRaises(subprocess.TimeoutExpired):
                run_command([sys.executable, '-c', parent, child], cwd=directory,
                            timeout_s=.5, grace_s=.2, phase='descendant-timeout', capture=True)
            heartbeat = root / 'heartbeat'
            self.assertTrue(heartbeat.exists(), 'The child must actually start')
            stamp = heartbeat.read_text()
            time.sleep(.12)
            self.assertEqual(stamp, heartbeat.read_text(), 'Timed-out child is still writing')

    @unittest.skipUnless(os.name == 'posix', 'POSIX controller interruption validation')
    def test_interrupted_controller_cleans_up_its_separate_worker_group(self):
        with tempfile.TemporaryDirectory() as directory:
            heartbeat = Path(directory) / 'heartbeat'
            child = 'import pathlib,time,sys; p=pathlib.Path(sys.argv[1]);\nwhile True: p.write_text(str(time.monotonic())); time.sleep(.02)'
            controller = ('import signal,sys\nfrom tools.bounded_process import run_command\n'
                          'def stop(sig,frame): raise SystemExit(143)\n'
                          'signal.signal(signal.SIGTERM,stop)\n'
                          'run_command([sys.executable,"-c",sys.argv[1],sys.argv[2]],cwd=".",timeout_s=30,phase="interrupt")')
            process = subprocess.Popen([sys.executable, '-c', controller, child, str(heartbeat)],
                                       stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True)
            try:
                deadline = time.monotonic() + 3
                while not heartbeat.exists() and time.monotonic() < deadline:
                    time.sleep(.01)
                self.assertTrue(heartbeat.exists(), 'Validation worker did not start')
                process.terminate()
                process.communicate(timeout=3)
                self.assertEqual(143, process.returncode)
                stamp = heartbeat.read_text()
                time.sleep(.12)
                self.assertEqual(stamp, heartbeat.read_text(), 'Interrupted controller left its worker running')
            finally:
                if process.poll() is None:
                    process.kill()
                    process.communicate(timeout=3)


if __name__ == '__main__':
    unittest.main()

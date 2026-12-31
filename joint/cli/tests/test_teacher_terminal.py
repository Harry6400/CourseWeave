from contextlib import redirect_stdout
from io import StringIO
import unittest
from unittest.mock import patch, Mock

from agent import NAMES, dispatch
from wenshu_cli.common import Problem
from wenshu_cli.main import parser
from wenshu_cli import teacher


class TerminalControls(unittest.TestCase):
    def setUp(self):
        self.specs = [dict(name=n,label=n,mode=m,personal=p) for n,m,p in [
            ("task.list","read",False), ("task.create","write",False),
            ("task.delete","confirm",False), ("grade.correct","confirm",True)]]
        self.row = {"id":7,"grant":{"label":"本机", "level":2,"policyVersion":3}}
        self.client = Mock(host="127.0.0.1", port=18138)
        self.client.context.return_value = {"grantId":7}
        self.items = [{"id":3, "request":{"keyId":7,"action":"task.delete","args":{"taskId":45},
                                          "fingerprint":"immutable","label":"删除任务"}}]
        output = redirect_stdout(StringIO())
        self.output = output.__enter__()
        self.addCleanup(output.__exit__,None,None,None)

    def test_denied_to_mcp_and_pipes(self):
        for name in ("authorize","pending","decide"):
            self.assertNotIn(name, NAMES)
            with self.assertRaises(Problem):
                dispatch(Mock(), name, {})
        with patch("sys.stdin.isatty",return_value=False), patch("getpass.getpass") as prompt, self.assertRaises(Problem):
            teacher.execute(self.client, parser().parse_args(["pending"]))
        self.client.context.assert_not_called()
        prompt.assert_not_called()

    def test_wildcard_never_downgrades_risk(self):
        perms, skipped = teacher.select(self.specs, self.row["grant"], parser().parse_args(["authorize","--allow","*"]))
        self.assertEqual(perms, {"task.list":"read","task.create":"write","task.delete":"confirm"})
        self.assertEqual(skipped, {"grade.correct"})
        args = parser().parse_args(["authorize","--allow","task.*","--confirm","task.create","--deny","task.list"])
        self.assertEqual(teacher.select(self.specs, self.row["grant"], args)[0],
                         {"task.create":"confirm","task.delete":"confirm"})

    def test_versioned_policy_requires_exact_input(self):
        args = parser().parse_args(["authorize","--read","task.*"])
        call = Mock(return_value=self.specs)
        with patch("builtins.input",return_value="yes"):
            teacher.authorize(self.row,call,args)
        call.assert_called_once_with("/operations")
        with patch("builtins.input",return_value="授权 7"):
            teacher.authorize(self.row,call,args)
        call.assert_called_with("/grants/7/operations",{"permissions":{"task.list":"read"},"wholeCourse":True,"version":3})

    def test_single_decision_binds_key_and_fingerprint(self):
        args = parser().parse_args(["decide","3"])
        for phrase, approval in [("执行 3",True),("拒绝 3",False),("执行 4",None),("",None)]:
            call = Mock(side_effect=[self.items,None])
            with patch("builtins.input",return_value=phrase):
                teacher.review(self.row, call, args)
            self.assertIn('"taskId": 45',self.output.getvalue())
            if approval is None:
                call.assert_called_once_with("/operations/pending")
            else:
                call.assert_called_with("/operations/3/decision",{"approve":approval,"fingerprint":"immutable"})
        self.items[0]["request"]["keyId"]=8
        with self.assertRaises(Problem):
            teacher.review(self.row,Mock(return_value=self.items),args)

    def test_logout_on_failure_no_credential_output(self):
        with patch("sys.stdin.isatty",return_value=True),patch("sys.stdout.isatty",return_value=True), \
             patch("sys.stderr.isatty",return_value=True),patch("getpass.getpass",side_effect=["teacher","password"]), \
             patch.object(teacher,"exchange",side_effect=[{"token":"ticket","user":{"userType":"TEACHER"}},[self.row],None]) as exchange:
            with self.assertRaises(Problem):
                with teacher.session(self.client):
                    raise Problem("stop")
            exchange.assert_called_with(self.client,"/api/auth/logout",{},"ticket")
        self.assertNotIn("password",self.output.getvalue())
        self.assertNotIn("ticket",self.output.getvalue())

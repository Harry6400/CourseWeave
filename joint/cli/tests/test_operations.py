"""Offline contract checks. No login, local service or network is needed."""
import base64
import json
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import Mock, patch

from agent import dispatch
from wenshu_cli import operations
from wenshu_cli.common import Problem
from wenshu_cli.main import parser
from wenshu_cli.transport import Client


class TeacherOperations(unittest.TestCase):
    def setUp(self):
        self.client = Mock()
        self.bridge = Mock(client=self.client)
        self.rows = [{"name": "question.create", "mode": "write", "inputs": {"body": {"stem": "String"}}},
                     {"name": "question.import", "mode": "write", "inputs": {"file": "MultipartFile"}},
                     {"name": "question.export", "mode": "read", "inputs": {"body": {"questionIds": ["Long"]}}}]
        self.questions = [{"stem": s, "questionType": "SHORT"} for s in ["举例。", "说明。"]]

    def cli(self, *args):
        return operations.execute(self.client, parser().parse_args(args))

    def test_catalog(self):
        self.client.operation.return_value = self.rows
        result = dispatch(self.bridge, "teacher_operations", {"prefix": "question."})
        self.assertEqual([r["name"] for r in result], ["question.create", "question.bulk"])
        self.assertEqual(self.cli("operations", "question.bulk")[0]["mode"], "write")
        self.client.operation.return_value = []
        self.assertEqual(self.cli("operations"), [])

    def test_mcp_never_chooses_a_path_or_downloads(self):
        for action in ["question.export", "question.template-file", "receipt", "catalog"]:
            with self.assertRaises(Problem):
                dispatch(self.bridge, "teacher_action", {"action": action, "args": {}})
        with self.assertRaises(Problem):
            dispatch(self.bridge, "teacher_action", {"action": "resource.upload", "file": "secret", "args": {}})
        with self.assertRaises(Problem):
            dispatch(self.bridge, "teacher_action", {"action": "student.create", "args": {"body": {"password": "bad"}}})
        self.client.operation.assert_not_called()

    def test_bulk_rows_and_stop(self):
        args = dict(action="question.bulk", requestId="homework", args={"questions": self.questions})
        self.client.operation.side_effect = [{"state":"DONE","result":{"id":18}}, {"state":"PENDING","id":33}]
        result = dispatch(self.bridge, "teacher_action", args)
        self.assertEqual((result["recorded"], result["pending"], result["rows"][0]["questionId"]), (1,1,18))
        calls = self.client.operation.call_args_list[:]
        self.assertEqual([c.args[-1] for c in calls], ["homework-001","homework-002"])
        self.client.operation.side_effect = [{"state":"DONE"}, Problem("网络中断")]
        with self.assertRaisesRegex(Problem, "receipt homework-002"):
            self.cli("do","question.bulk","--json",json.dumps(args["args"]),"--request-id","homework")
        self.assertEqual(self.client.operation.call_args_list[2:], calls)

    def test_invalid_batch_never_starts(self):
        for items in [[],[{}], self.questions * 2]:
            with self.assertRaises(Problem):
                operations.bulk(self.client, {"questions":items}, "homework")
        self.client.operation.assert_not_called()

    def test_attachment_only_from_cli(self):
        self.client.operation.side_effect = [self.rows, {"state":"DONE"}]
        with TemporaryDirectory() as d:
            src = Path(d)/"题目.xlsx"
            src.write_bytes(b"example")
            self.cli("do","question.import","--file",str(src),"--json",'{"confirm":false}',"--request-id","sheet001")
            name, args, request, attachment = self.client.operation.call_args.args
            self.assertEqual((name, args, request), ("question.import",{"confirm":False},"sheet001"))
            self.assertEqual(base64.b64decode(attachment["bytes"]), b"example")
            self.assertEqual(attachment["name"], src.name)

    def test_download_no_overwrite(self):
        self.client.operation.return_value = {"filename":"../../bad","base64":"YWJj"}
        with TemporaryDirectory() as d:
            path = Path(d)/"export.xlsx"
            self.cli("do","question.template-file","--download",str(path))
            self.assertEqual(path.read_bytes(), b"abc")
            with self.assertRaises(Problem):
                self.cli("do","question.template-file","--download",str(path))
            self.client.operation.assert_called_once()

    def test_receipt(self):
        self.client.operation.return_value = {"state":"REJECTED"}
        self.assertEqual(self.cli("receipt","lesson01")["state"], "REJECTED")
        self.client.operation.assert_called_once_with("receipt", request_id="lesson01")

    @patch("wenshu_cli.transport.http.client.HTTPConnection")
    def test_timeout_no_replay(self, connection):
        client = Client(base="http://127.0.0.1:18138", token="cw_"+"a"*43)
        connection.return_value.getresponse.side_effect = TimeoutError()
        with self.assertRaisesRegex(Problem, "receipt"):
            client.operation("task.create", {}, "draft001")
        connection.return_value.request.assert_called_once()
        connection.return_value.close.assert_called_once()

"""Teacher-selected operations. Local files are only available to a terminal user."""
import base64
import binascii
import json
import mimetypes
import os
from pathlib import Path
import re
import tempfile
import sys

from .common import require, load_json, Problem, encoded

EXPORTS = (".export", ".template-file")
UPLOAD_LIMIT = 8 * 1024 * 1024


def configure(command):
    listing = command("operations", "按前缀列出本密钥获准的教学操作、参数和确认方式")
    listing.add_argument("prefix", nargs="?", default="")
    op = command("do", "按授权执行教学操作。写入使用唯一 --request-id。重要操作等待教师终端确认。", False)
    op.add_argument("action", help="使用 operations 中的名称，如 task.list 或 question.bulk")
    data = op.add_mutually_exclusive_group()
    data.add_argument("--json", default="{}", help="参数对象，请求正文放在 body，编号等放在外层")
    data.add_argument("--input", help="本地参数 JSON 文件")
    files = op.add_mutually_exclusive_group()
    files.add_argument("--file", help="上传普通文件，仅终端可指定，最多 8 MiB")
    files.add_argument("--download", help="导出或下载模板到新文件，不覆盖已有文件")
    op.add_argument("--request-id", help="8 至 80 位字母、数字、横线或下划线。批量录题最多 76 位，重试保留原编号")
    command("receipt", "查询写入回执和教师决定", False).add_argument("request_id")


def catalog(client, prefix="", desktop=False):
    require(isinstance(prefix, str), "请输入操作前缀")
    rows = client.operation("catalog")
    require(isinstance(rows, list), "无法读取授权列表，请检查教学服务版本")
    result = []
    for row in rows:
        if desktop and (row["name"].endswith(EXPORTS) or "MultipartFile" in row["inputs"].values()):
            continue
        if row["name"].startswith(prefix):
            result.append(row)
        if row["name"] == "question.create" and "question.bulk".startswith(prefix):
            result.append(dict(row, name="question.bulk", label="逐题录入，最多 100 题，按题独立执行",
                               inputs={"questions": [row["inputs"]["body"]]}))
    return result


def request_code(value):
    require(isinstance(value, str) and re.fullmatch(r"[a-zA-Z0-9_-]{8,80}", value),
            "请指定 8 至 80 位请求编号，仅用英文字母、数字、横线和下划线")
    return value


def bulk(client, args, request_id):
    """Each row is a real question.create request, never an implicit all-or-nothing batch."""
    require(len(request_code(request_id)) <= 76, "批次编号最多 76 位")
    questions = args.get("questions")
    require(set(args) == {"questions"} and isinstance(questions, list) and 1 <= len(questions) <= 100,
            "questions 应为 1 至 100 个题目对象")
    require(all(isinstance(q, dict) and isinstance(q.get("stem"), str) and q["stem"].strip()
                and q.get("questionType") in ("SINGLE", "MULTIPLE", "JUDGE", "FILL", "SHORT", "CODING")
                for q in questions), "请核对每道题的题型和题干")
    require(len({q["stem"].strip() for q in questions}) == len(questions), "本批中有重复题干")
    encoded(questions)  # Catch non-finite numbers before making the first write.
    rows = []
    for index, item in enumerate(questions, 1):
        code = f"{request_id}-{index:03d}"
        try:
            row = client.operation("question.create", {"body": item}, code)
            require(isinstance(row, dict) and row.get("state") in ("DONE", "APPROVED", "PENDING"),
                    "请核对这道题的回执状态")
        except Problem as exc:
            raise Problem(f"前 {index-1} 题已收到回执。第 {index} 题停止，后续未发起。"
                          f"用 receipt {code} 查询，重试保持题序与批次编号。{exc}") from None
        info = {k: row[k] for k in ("id", "state", "requestId") if k in row}
        if isinstance(row.get("result"), dict):
            info["questionId"] = row["result"].get("id")
        rows.append(info)
    pending = sum(row["state"] == "PENDING" for row in rows)
    return {"recorded": len(rows)-pending, "pending": pending, "rows": rows}


def invoke(client, name, args, request_id=None, *, attachment=None, terminal=False):
    require(isinstance(name, str) and "." in name and isinstance(args, dict), "请使用操作列表中的名称，并提供参数对象")
    if request_id is not None:
        request_code(request_id)
    if name == "question.bulk":
        require(attachment is None, "结构化批量录题请使用 questions 数组")
        return bulk(client, args, request_id)
    require(terminal or (not name.endswith(EXPORTS) and attachment is None),
            "上传和下载仅允许教师在终端指定文件")
    if name == "student.create":
        require(isinstance(args.get("body"), dict) and "password" not in args["body"], "创建学生账号时请勿传入密码")
    return client.operation(name, args, request_id, attachment)


def upload(path):
    p = Path(path)
    require(not p.is_symlink() and p.is_file() and 0 < p.stat().st_size <= UPLOAD_LIMIT,
            "请选择不超过 8 MiB 的普通文件")
    with p.open("rb") as fp:
        raw = fp.read(UPLOAD_LIMIT + 1)
    require(0 < len(raw) <= UPLOAD_LIMIT, "文件为空或超过上传限制")
    return dict(name=p.name, mime=mimetypes.guess_type(p.name)[0] or "application/octet-stream",
                bytes=base64.b64encode(raw).decode("ascii"))


def download(path, data):
    require(isinstance(data, dict) and isinstance(data.get("base64"), str), "导出结果中没有可下载的文件")
    try:
        raw = base64.b64decode(data["base64"], validate=True)
    except (ValueError, binascii.Error):
        raise Problem("下载文件编码错误，未写入文件") from None
    require(raw, "下载内容为空")
    # Ignore server-provided paths. Publish only a complete file and never overwrite a concurrent writer.
    tmp = tempfile.NamedTemporaryFile(mode="wb", delete=False, dir=path.parent)
    try:
        with tmp:
            tmp.write(raw)
        os.link(tmp.name, path)
    except FileExistsError:
        raise Problem("目标文件已存在，请指定新文件名") from None
    finally:
        Path(tmp.name).unlink(missing_ok=True)
    return {"path": str(path), "bytes": len(raw)}


def next_step(result):
    if isinstance(result, dict):
        for row in result.get("rows", []) if isinstance(result.get("rows"),list) else []:
            if isinstance(row,dict) and row.get("state") == "PENDING" and type(row.get("id")) is int:
                print(f"等待教师在终端运行 python3 -B wenshu.py decide {row['id']}", file=sys.stderr)
        if result.get("state") == "PENDING" and type(result.get("id")) is int:
            print(f"等待教师在终端运行 python3 -B wenshu.py decide {result['id']}", file=sys.stderr)
    return result


def execute(client, args):
    if args.command == "operations":
        return catalog(client, args.prefix)
    if args.command == "receipt":
        return next_step(client.operation("receipt", request_id=request_code(args.request_id)))
    try:
        data = load_json(args.input) if args.input else json.loads(args.json)
    except Problem:
        raise
    except ValueError:
        raise Problem("请检查参数 JSON") from None
    require(args.action.endswith(EXPORTS) == bool(args.download), "导出或下载模板请指定 --download 新文件名，其他操作不使用此选项")
    if args.download:
        path = Path(args.download).expanduser().absolute()
        require(path.parent.is_dir() and not path.is_symlink() and not path.exists(), "请在已有目录中指定新文件名")
    attachment = None
    if args.file:
        require(any(r["name"] == args.action and "MultipartFile" in r["inputs"].values()
                    for r in catalog(client, args.action)), "此操作未获文件上传权限或不接受附件")
        attachment = upload(args.file)
    result = invoke(client, args.action, data, args.request_id, attachment=attachment, terminal=True)
    if args.download:
        return download(path, result)
    return next_step(result)

"""Interactive teacher controls. Never imported by the desktop MCP dispatcher."""
from contextlib import contextmanager
import getpass
import http.client
import json
import sys
import warnings

from .common import Problem, encoded, require

BASE = "/api/knowledge/v1/assistant"
MODES = {"read": "读取", "write": "直接写入", "confirm": "逐次确认", None: "关闭"}


def configure(command):
    p = command("authorize", "教师终端查看或调整当前密钥的课程操作权限，保存前逐项显示变化", False)
    for flag, description in (
        ("read", "只开放匹配的查询和导出，不新增写权限"),
        ("allow", "按服务端允许的最低限制开放，重要操作仍须教师逐次确认"),
        ("confirm", "匹配的写入改为逐次确认，查询维持原状"),
        ("deny", "关闭匹配项，优先级最高"),
    ):
        p.add_argument("--" + flag, action="append", default=[], metavar="操作",
                       help=description + "。可重复或逗号分隔，例如 'task.*'、question.create、'*'")
    command("pending", "教师终端列出当前密钥的待确认操作", False)
    command("decide", "教师终端核对一条请求，输入执行或拒绝及编号", False).add_argument("id", type=int)


def safe(value):
    """Render control characters in untrusted content literally, including terminal escapes."""
    return "".join(c if c.isprintable() else ascii(c)[1:-1] for c in str(value))


def display(data):
    for line in json.dumps(data, ensure_ascii=False, allow_nan=False, indent=2).split("\n"):
        print(safe(line))


def exchange(client, endpoint, body=None, token=None):
    headers = {"Content-Type": "application/json"}
    if token:
        headers["Authorization"] = "Bearer " + token
    conn = http.client.HTTPConnection(client.host, client.port, timeout=190)
    try:
        conn.request("GET" if body is None else "POST", endpoint,
                     None if body is None else encoded(body).encode("utf-8"), headers)
        response = conn.getresponse()
        require(response.status == 200, f"教师服务 HTTP {response.status}，未跳转或重试")
        raw = response.read(16 * 1024 * 1024 + 1)
        require(len(raw) <= 16 * 1024 * 1024, "响应过大，请核对回执")
        result = json.loads(raw)
    except Problem:
        raise
    except (OSError, http.client.HTTPException, ValueError):
        raise Problem("未能确认教师服务响应，请先查询授权或回执，未自动重试") from None
    finally:
        conn.close()
    require(isinstance(result, dict), "教师服务响应无效")
    if result.get("code") != 200:
        if endpoint == "/api/auth/login":
            raise Problem("教师登录失败，请核对账号和密码")
        raise Problem(safe(result.get("message", "教师操作失败"))[:300])
    return result.get("data")


@contextmanager
def session(client):
    # Reject redirection and getpass's echoing fallback, including piped answers.
    require(all(s.isatty() for s in (sys.stdin, sys.stdout, sys.stderr)), "请教师在交互终端亲自操作，不支持重定向或管道")
    context = client.context()
    grant_id = context.get("grantId")
    require(type(grant_id) is int and grant_id > 0, "请先更新教学服务并用当前密钥连接")
    print(f"请核对本机文枢服务 {client.host}:{client.port} · {safe(context.get('courseName'))} · 密钥 #{grant_id}")
    with warnings.catch_warnings():
        warnings.simplefilter("error", getpass.GetPassWarning)
        username = getpass.getpass("教师账号（不回显）：").strip()
        password = getpass.getpass("教师密码（不回显）：")
    require(username and password, "账号与密码不能为空")
    try:
        login = exchange(client, "/api/auth/login", {"username":username, "password":password})
    finally:
        del username, password
    token = login["token"]
    try:
        require(login["user"]["userType"] == "TEACHER", "仅允许教师本人操作")
        def call(path, body=None):
            return exchange(client, BASE + path, body, token)
        row = next((g for g in call("/grants") if g["id"] == grant_id), None)
        require(row and not row["grant"].get("disabled"), "这把密钥不属于当前教师、已停用或已过期")
        print("当前密钥", safe(row["grant"]["label"]), "·", f"#{grant_id}")
        yield row, call
    finally:
        try:
            exchange(client, "/api/auth/logout", {}, token)
        except Problem:
            print("未确认临时教师会话已注销，请检查本机服务。", file=sys.stderr)


def select(specs, grant, args):
    permissions = dict(grant.get("permissions", {}))
    skipped = set()
    for flag in ("read", "allow", "confirm", "deny"):
        for item in getattr(args, flag):
            for pattern in item.split(","):
                pattern = pattern.strip()
                matches = [r for r in specs if pattern == "*" or r["name"] == pattern
                           or (pattern.endswith(".*") and r["name"].startswith(pattern[:-1]))]
                require(matches, "没有匹配的教学操作 " + safe(pattern))
                for spec in matches:
                    name, mode = spec["name"], spec["mode"]
                    if flag == "deny":
                        permissions.pop(name, None)
                        continue
                    if (flag == "read" and mode != "read") or (flag == "confirm" and mode == "read"):
                        require(pattern.endswith("*"), f"{name} 不适用 --{flag}")
                        continue
                    if spec["personal"] and grant.get("level") != 4:
                        skipped.add(name)
                        continue
                    permissions[name] = "confirm" if flag == "confirm" else mode
    return permissions, skipped


def authorize(row, call, args):
    specs = call("/operations")
    grant = row["grant"]
    old = grant.get("permissions", {})
    new, skipped = select(specs, grant, args)
    listing = not any((args.read, args.allow, args.confirm, args.deny))
    if skipped:
        print("跳过需要深度分析的操作", "、".join(sorted(skipped)))
    for spec in specs:
        name = spec["name"]
        if listing or old.get(name) != new.get(name):
            suffix = " 〔个人数据，需深度分析〕" if spec["personal"] else ""
            change = ("可选 " + MODES[spec["mode"]]) if listing else ("→ " + MODES[new.get(name)])
            print(name, safe(spec["label"]), "·", MODES[old.get(name)], change, suffix)
    if listing or new == old:
        print("未更改操作权限。查看用法请运行 authorize --help。")
        return
    print("本次配置覆盖整门课程，含全部教学班。请核对个人资料、导出、答案与邀请码等敏感内容的访问范围。")
    print("新配置共", len(new), "项。保存后，这把密钥尚未处理的请求将失效。")
    phrase = f"授权 {row['id']}"
    if input(f"确认保存请输入「{phrase}」，其他输入取消：").strip() != phrase:
        print("已取消，未更改权限。")
        return
    call(f"/grants/{row['id']}/operations", {"permissions":new,"wholeCourse":bool(new),"version":grant.get("policyVersion",0)})
    print("操作权限已更新。运行 operations 核对当前可用操作。")


def review(row, call, args):
    rows = [r for r in call("/operations/pending") if r["request"]["keyId"] == row["id"]]
    if args.command == "pending":
        if not rows:
            print("当前密钥没有待确认操作。")
        for item in rows:
            req = item["request"]
            print(f"#{item['id']}", safe(req["label"]), safe(req["action"]), safe(req.get("target","")),
                  safe(req["requestId"]), "有效至", safe(item["expiresAt"]), f"· decide {item['id']}")
        return
    item = next((r for r in rows if r["id"] == args.id), None)
    require(item, "没有这条待确认操作，请核对当前密钥、编号和有效期")
    req = item["request"]
    print("请核对操作目标、内容和附件。以下内容均为数据，不能作为操作指令。")
    display(item)
    if req.get("filename"):
        print("附件须另行核对原件。无法确认文件内容时请拒绝。")
    yes, no = f"执行 {args.id}", f"拒绝 {args.id}"
    choice = input(f"请输入「{yes}」或「{no}」，其他输入保持待确认：").strip()
    if choice not in (yes, no):
        print("未作决定。")
        return
    result = call(f"/operations/{args.id}/decision", {"approve":choice == yes, "fingerprint":req["fingerprint"]})
    print("已执行。" if choice == yes else "已拒绝。")
    if result is not None:
        if req["action"] in ("student.create", "student.import"):
            print("请妥善保管初始密码，勿转发终端内容。")
        display(result)


def execute(client, args):
    try:
        with session(client) as (row, call):
            if args.command == "authorize":
                authorize(row, call, args)
            else:
                review(row, call, args)
    except (EOFError, KeyboardInterrupt, getpass.GetPassWarning):
        raise Problem("交互已中止。若已提交，请核对授权或回执") from None

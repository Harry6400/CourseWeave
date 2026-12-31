import unittest
from unittest.mock import Mock
from wenshu_cli.teaching import invoke
from wenshu_cli.common import Problem

class TeachingTools(unittest.TestCase):
    def setUp(self):
        self.api=Mock()
        self.api.context.return_value=dict(schema='wenshu.context.v1',courseId=700,graphVersion=1,level=3,
            nodes=[dict(id=46,name='函数'),dict(id=47,name='参数')],classes=[dict(id=700,name='01')],
            edges=[dict(source=46,target=47)],schedule=[])
        self.api.evidence.return_value=dict(unavailable=1,stems=dict(rows=['旧 题'],more=False))
        self.api.stage.return_value=dict(published=False)
        self.q=dict(type='SINGLE',stem='新题',options=['真','假'],answer='A',analysis='解析',points=2,nodeId=47)
        self.a=dict(classId=700,title='课前',minutes=10,rationale='同题需复核',probe='改变边界',questions=[self.q])
    def test_relations(self):
        self.assertEqual(invoke(self.api,'course_map',dict(nodeId=46))['nodes']['47'],'参数')
    def test_reject_unauthorized(self):
        self.api.context.return_value['level']=2
        with self.assertRaises(Problem):invoke(self.api,'preview_paper',self.a)
        self.api.stage.assert_not_called()
    def test_duplicate_and_bad_answer(self):
        for diff in [dict(stem='旧题'),dict(answer='C'),dict(nodeId=90),dict(points=-1)]:
            with self.assertRaises(Problem):invoke(self.api,'preview_paper',dict(self.a,questions=[dict(self.q,**diff)]))
        self.api.stage.assert_not_called()
    def test_paper(self):
        self.a['questions'].append(dict(self.q,type='SHORT',options=[],answer='return n',stem='手写代码',points=8))
        r=invoke(self.api,'preview_paper',self.a)
        self.assertEqual((r['total'],r['published'],r['unavailableHistory']),(10,False,1))
        self.assertEqual(self.api.stage.call_args.args[0][0]['proposal']['description'],'同题需复核')

import json
from pathlib import Path
import unittest
from seed import fixtures


class DeliveryTest(unittest.TestCase):
    def test_classroom_materials(self):
        tables = {}
        for g in fixtures()['tables']:
            by_id = tables.setdefault(g['table'], {})
            for values in g['rows']:
                self.assertEqual(len(g['columns']), len(values))
                row = dict(zip(g['columns'], values))
                key = row.get('id',row.get('user_id',row.get('task_id')))
                self.assertIsNotNone(key, g['table'])
                self.assertNotIn(key, by_id, g['table'])
                by_id[key] = row
        for name, count in dict(knowledge_node=132, knowledge_edge=257, question=307,
                                exam_paper=4, teaching_record=4, task_submission=120,
                                learning_task=10, exam_attempt=87).items():
            self.assertEqual(len(tables[name]), count, name)
        for row in tables['exam_paper_question'].values():
            if row['paper_id'] in ('9','11'):
                self.assertIn(row['question_id'], tables['question'])
                for node in json.loads(row['knowledge_node_ids_json']):
                    self.assertIn(str(node), tables['knowledge_node'])
        self.assertEqual(tables['learning_task']['71022']['score_component'], '')
        for sid in ('901','902'):
            self.assertEqual(tables['task_submission'][sid]['status'], 'SUBMITTED')
        for n in range(1,5):
            self.assertIn(f'@lesson{n}@', json.dumps(tables['teaching_record']))

    def test_teaching_workflow(self):
        app = json.loads(Path(__file__).with_name('teaching.yml').read_text(encoding='utf8'))
        flow = app['workflow']
        self.assertEqual(app['app']['mode'], 'workflow')
        self.assertEqual([v['value'] for v in flow['environment_variables']], [''])
        nodes = {n['data']['type']:n['data'] for n in flow['graph']['nodes']}
        self.assertEqual({v['variable'] for v in nodes['start']['variables']},
                         {'system_prompt', 'chat_context'})
        self.assertTrue(nodes['http-request']['url'].startswith('https://api.openai.com/v1/responses'))
        self.assertIn('end', nodes)
        self.assertEqual(nodes['http-request']['authorization']['config']['api_key'],'{{#env.OPENAI_API_KEY#}}')
        pack,parse=[x['data']['code'] for x in flow['graph']['nodes'] if x['data']['type']=='code']
        scope={}
        exec(pack,scope)
        body=json.loads(scope['main']('生成 JSON','课程材料')['request'])
        self.assertEqual(body['model'],'gpt-6-luna')
        self.assertFalse(body['store'])
        self.assertIn('JSON',body['input'])
        exec(parse,scope)
        result=scope['main'](json.dumps(dict(status='completed',output=[
            dict(type='message',content=[dict(type='output_text',text='{}')])])))
        self.assertEqual(result['result'],'{}')

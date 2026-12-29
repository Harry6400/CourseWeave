import unittest
from unittest.mock import patch
import connect


class SetupTests(unittest.TestCase):
    def test_basic_never_uses_hidden_fields(self):
        self.assertEqual(connect.settings(dict(mode='basic',key='unused'))[0],{})

    def test_direct_isolation(self):
        with patch('connect.parameters') as lookup:
            env,_=connect.settings(dict(mode='GEMINI',key='example-value',base='https://invalid.example/v1'))
            self.assertEqual(set(env),{'AI_PROVIDER','AI_ENABLED','GEMINI_API_KEY'})
            self.assertEqual(env['AI_PROVIDER'],'GEMINI')
            lookup.assert_not_called()

    def test_compatible(self):
        env,_=connect.settings(dict(mode='SILICONFLOW',key='sample-test',base='https://provider.example/v1/',model='family/test-2'))
        self.assertEqual(env['AI_BASE_URL'],'https://provider.example/v1')
        self.assertEqual(env['AI_MODEL'],'family/test-2')
        for value in ['','key\r\ntest','Bearer invalid']:
            with self.assertRaises(ValueError):
                connect.validate_key(value)

    def test_url(self):
        for value in ['http://remote.example/v1','https://example.org/v1?token=x',
                      'https://a@b.test/v1','http://localhost:123/apps','file:///etc','https://a.test:70000/v1']:
            with self.assertRaises(ValueError):
                connect.endpoint(value)
        self.assertEqual(connect.endpoint('http://127.0.0.1:18400/v1'),'http://127.0.0.1:18400/v1')

    def test_wrong_key(self):
        with patch('connect.parameters',return_value={'system_prompt','paper_context'}):
            with self.assertRaisesRegex(ValueError,'homework_context'):
                connect.settings(dict(mode='DIFY',base='https://api.dify.ai/v1',homework='sample-test'))

    def test_dify_selective(self):
        with patch('connect.parameters',return_value={'homework_context','system_prompt'}):
            env,_=connect.settings(dict(mode='DIFY',base='https://api.dify.ai/v1',homework='sample-test'))
            self.assertEqual(env['SMART_COURSE_DIFY_HOMEWORK_GRADING_WORKFLOW_KEY'],'sample-test')
            self.assertEqual(env['AI_SCENES_CHAT_PROVIDER'],'DISABLED')
            self.assertNotIn('SMART_COURSE_DIFY_APP_KEY',env)

    def test_chatflow_and_workflow_keys(self):
        for fields,name in [(set(),'APP'),({'system_prompt','chat_context'},'CHAT_WORKFLOW')]:
            with patch('connect.parameters',return_value=fields):
                env,_=connect.settings(dict(mode='DIFY',base='https://api.dify.ai/v1',chat='sample-test'))
                self.assertEqual(env['SMART_COURSE_DIFY_'+name+'_KEY'],'sample-test')

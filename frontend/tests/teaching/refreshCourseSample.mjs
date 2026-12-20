// Run from frontend after exporting a synthetic course from the backend template test.
import {readFile, writeFile} from 'node:fs/promises'
const input = JSON.parse(await readFile(process.argv[2] ?? '../backend/target/tmp/python-course-template.json','utf8'))
if (input.courseId !== 91 || input.nodes.length !== 126 || input.edges.length !== 345 ||
  [...input.nodes,...input.edges].some(v => v.sourceType !== 'TEMPLATE' || v.deleted)) throw Error('需要完整的测试模板')
const select = (values, keys) => values.map(v=>JSON.stringify(Object.fromEntries(keys.map(k=>[k,v[k]]))))
const nodes = select(input.nodes, ['id','courseId','nodeCode','nodeName','description','difficulty','level','parentId','sourceType','status'])
const edges = select(input.edges, ['id','sourceNodeId','targetNodeId','relationType','sourceType','weight'])
const rows = values => '[\n    '+values.join(',\n    ')+'\n  ]'
await writeFile(new URL('courseSample.json',import.meta.url),
  '{\n  "courseId": 91,\n  "graphVersion": 3,\n  "nodes": '+rows(nodes)+',\n  "edges": '+rows(edges)+'\n}\n')

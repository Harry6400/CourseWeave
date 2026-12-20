export function lecture(text:string){
  const lines=text.trim().split(/\r?\n/)
  const packages=[...new Set(Array.from(text.matchAll(/\b(?:import|from)\s+(\w+)/g),m=>m[1]!))]
  const versions=Array.from(text.matchAll(/\b[\w.-]+\s*(?:==|>=|<=|~=|>|<| )\s*v?\d+(?:\.\d+)*/gi),m=>m[0])
  const examples:{code:string;output:string}[]=[]
  for(let i=0;i<lines.length;i++){
    let code=lines[i]!.trim()
    if(!code.startsWith('>>>')) continue
    const output:string[]=[]
    while(lines[i+1]?.trim().startsWith('...'))code+='\n'+lines[++i]
    while(lines[i+1]?.trim()&&!/^\s*(>>>|~~~|\x60{3})/.test(lines[i+1]!))output.push(lines[++i]!)
    examples.push({code,output:output.join('\n')})
  }
  if(text.trim()&&!examples.length){
    const [code,output]=text.split(/(?:预期输出|输出|Output)\s*[:：]/i)
    examples.push({code:code!,output:output??''})
  }
  const risks:string[]=[]
  if(!versions.length)risks.push('请注明 Python 和第三方包的版本。')
  if(/pandas/i.test(text)&&/\.append\(/.test(text))risks.push('若是 DataFrame.append，pandas 2 起请改用 concat。')
  if(/read_(csv|excel)/.test(text))risks.push('核对数据文件路径、编码和读取引擎。')
  if(examples.some(e=>!e.output.trim()&&!/^>>>\s*(?:(?:import|from)\s|[a-z_]\w*\s*=(?!=))/i.test(e.code)))risks.push('有示例缺少预期输出，请补充或确认没有返回值。')
  return {packages,versions,examples,risks}
}

const tips:Record<string,string[]>={
  KeyError:['打印列名或字典键，核对空格和大小写。','换成缺失键时，应该跳过还是提示？'],
  TypeError:['逐个检查操作数类型和函数签名。','若输入是字符串，转换放在哪里？'],
  ValueError:['核对实际值与允许的格式。','空字符串该怎样处理？'],
  IndexError:['比较下标与序列长度。','换成空列表会怎样？'],
  NameError:['检查拼写、作用域和单元格运行顺序。','重启内核后哪些定义会消失？'],
  FileNotFoundError:['核对工作目录和文件名。','换一台电脑路径还有效吗？'],
  ModuleNotFoundError:['比对解释器路径与依赖安装环境。','怎样证明内核用的是这个环境？'],
  AttributeError:['核对对象类型和库版本。','换成列表后还有该方法吗？'],
  SyntaxError:['检查括号、冒号和上一行引号。','删掉哪个符号会重现？'],
  ZeroDivisionError:['检查分母来源。','零值和缺失值怎么区分？'],
}
export function explain(text:string){
  const lines=text.trim().split(/\r?\n/).map(l=>l.trim())
  let i=lines.length-1
  while(i>=0&&!/^\w+Error\b/.test(lines[i]!))i--
  if(i<0)return
  const message=lines[i]!
  let frame=i-1
  while(frame>=0&&!/^File .+line \d+/.test(lines[frame]!))frame--
  const source=lines[frame>=0?frame+1:i-1]
  return {message,line:lines[frame]?.match(/line (\d+)/)?.[1],source:source===message?'':source,
    guide:tips[message.match(/^\w+/)![0]!]??['从最后一帧核对参数和值。','怎样最小化复现？']}
}

export interface Report {rows:number; hidden:boolean; flags:string[]; preview:string[]}
export function scanCsv(text:string):Report{
  const flags=new Set<string>(),preview:string[]=[]
  let rows=0,col=0,value='',quoted=false,masks:string[]=[]
  const csv=text.trim()+'\n'
  if(!text.trim())throw Error('空文件')
  for(let i=0;i<csv.length;i++){
    const c=csv[i]!
    if(c==='"'){
      if(quoted&&csv[i+1]==='"'){value+='"';i++}
      else quoted=!quoted
    }else if(!quoted&&',\t\n'.includes(c)){
      if(++col>128)throw Error('列数超限')
      const s=value.normalize('NFKC')
      if(/姓名|学号|电话|手机|身份证|邮箱|住址|成绩|密码|student[_ -]?(id|no)|name|phone|mail|address|score|password/i.test(s))flags.add(col+' 列 · 字段')
      if(/@[\w.-]+\.\w|(?:\d[ -]?){8}|pii|canary/i.test(s))flags.add(col+' 列 · 样本')
      if(/^\s*[=+@-]/.test(s))flags.add(col+' 列 · 疑似公式')
      if(col<=8)masks.push(s.trim()?'•••':'—')
      value=''
      if(c==='\n'){
        if(++rows<=5)preview.push(rows+' 行　'+masks.join('　'))
        masks=[]
        col=0
      }
    }else value+=c
  }
  if(quoted)throw Error('引号未闭合')
  return {rows,hidden:false,flags:[...flags],preview}
}

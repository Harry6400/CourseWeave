# 校园分时电费核验实验 · Python 3，仅用标准库
events = [
 ('A','01',12,1,1,110), ('B','01',0,1,1,60), ('A','01',0,1,1,100),
 ('B','01',12,1,1,68), ('A','01',12,1,1,110), ('B','01',24,1,1,78),
 ('A','01',24,1,1,0), ('X','01',12,1,1,500), ('A','01',18,1,1,None),
 ('A','01',24,2,2,2), ('B','01',24,2,2,74), ('A','01',12,2,2,112)]
meters = {('A','01'), ('B','01')}
resets = {('A','01',24): 110}
tariff = {12: 50, 24: 100}

def snapshot(batch):
    kept, rejected = {}, []
    for b, m, t, arrived, rev, reading in events:
        if arrived > batch:
            continue
        if (b,m) not in meters or reading is None or t not in (0,12,24):
            rejected.append((b,m,t))
            continue
        key = (b,m,t)
        if key not in kept or rev > kept[key][0]:
            kept[key] = (rev,reading)
    return kept, rejected

def settle(batch):
    kept, rejected = snapshot(batch)
    rows = []
    for b,m in sorted(meters):
        a,mid,end = [kept[b,m,t][1] for t in (0,12,24)]
        for t,x,y in [(12,a,mid),(24,mid,end)]:
            stop = resets.get((b,m,t))
            if stop is not None and stop < x:
                raise ValueError((b,t,'工单早于起点'))
            kwh = y-x if stop is None else stop-x+y
            if kwh < 0:
                raise ValueError((b,t,'缺少换表工单'))
            rows.append((b,t,kwh,kwh*tariff[t]))
    return rows, rejected

first, bad = settle(1)
events.reverse()
assert settle(1)[0] == first
events.reverse()
try:
    settle(2)
except ValueError as err:
    print('旧工单与新读数冲突，暂停复算', err)
else:
    raise AssertionError('未发现工单冲突')
resets['A','01',24] = 112
second, late_bad = settle(2)
for run, rows in [('首次结算',first),('次日复算',second)]:
    print(run)
    for building, hour, kwh, cents in rows:
        print(f'  {building} 楼 {hour-12:02d}–{hour:02d} 时   {kwh:2d} 度   {cents / 100:.2f} 元')
    total = sum(r[2] for r in rows)
    cost = sum(r[3] for r in rows)
    print(f'  合计 {total} 度，电费 {cost / 100:.2f} 元')
assert len(bad) == len(late_bad) == 2
assert first == [('A',12,10,500),('A',24,0,0),('B',12,8,400),('B',24,10,1000)]
assert second == [('A',12,12,600),('A',24,2,200),('B',12,8,400),('B',24,6,600)]
assert settle(1)[0][1][2] == 2

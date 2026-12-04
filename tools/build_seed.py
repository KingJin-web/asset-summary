# -*- coding: utf-8 -*-
"""把 seed-blocks.json 转成系统初始化用的 seed.json（科目字典 + 月度快照）"""
import json, os

here = os.path.dirname(os.path.abspath(__file__))
blocks = json.load(open(os.path.join(here, '..', 'seed-blocks.json'), encoding='utf-8'))

# 科目字典：名称 -> (分类, 性质, 排序, 备注)
# 这是脱敏示例模板，取值与 src/main/resources/seed/seed.sample.json 一致。
# 实际使用时替换成你自己的科目名（银行 / 支付账户 / 投资账户 / 负债等），
# 名称必须与 Excel 里「事由」列的文字完全一致，对不上的会被当作未知科目归入「其他」。
CATALOG = [
    ('示例储蓄卡', 'BANK', 'ASSET', 101),
    ('示例工资卡', 'BANK', 'ASSET', 102),
    ('示例支付宝', 'PAY', 'ASSET', 201),
    ('示例基金账户', 'INVEST', 'ASSET', 301),
    ('示例借出款', 'RECEIVABLE', 'ASSET', 401),
    ('示例信用卡', 'LIABILITY', 'LIABILITY', 501),
    ('示例公积金', 'VIRTUAL', 'VIRTUAL', 601),
]
REMARK = {
    '示例支付宝': '第三方支付分账',
    '示例借出款': '应收借款',
    '示例公积金': '虚拟资产，不计入净值',
}

known = {c[0] for c in CATALOG}
accounts = []
for name, cat, nature, sort in CATALOG:
    accounts.append({'name': name, 'category': cat, 'nature': nature,
                     'sortNo': sort, 'remark': REMARK.get(name)})

months = []
extra = set()
for b in blocks:
    merged = {}          # 同一科目当月可能有多条（如同一家银行的两张卡），合并求和
    order = []
    for name, amount, kind in b['items']:
        if name not in known:
            extra.add(name)
            accounts.append({'name': name, 'category': 'OTHER', 'nature': kind,
                             'sortNo': 900, 'remark': '导入时自动新增'})
            known.add(name)
        if name not in merged:
            merged[name] = 0.0
            order.append(name)
        merged[name] += amount
    for name, amount in b['virtual']:
        if name not in known:
            extra.add(name)
            accounts.append({'name': name, 'category': 'VIRTUAL', 'nature': 'VIRTUAL',
                             'sortNo': 900, 'remark': '导入时自动新增'})
            known.add(name)
        if name not in merged:
            merged[name] = 0.0
            order.append(name)
        merged[name] += amount
    records = [{'account': n, 'amount': round(merged[n], 2)} for n in order]
    months.append({'monthKey': b['month'], 'snapshotDate': b['date'],
                   'remark': b['note'], 'records': records})

out = {'accounts': accounts, 'months': months}
with open(os.path.join(here, '..', 'src', 'main', 'resources', 'seed', 'seed.json')
          if os.path.isdir(os.path.join(here, '..', 'src', 'main', 'resources', 'seed'))
          else os.path.join(here, '..', 'seed.json'), 'w', encoding='utf-8') as f:
    json.dump(out, f, ensure_ascii=False, indent=1)
print('accounts=%d months=%d extra=%s' % (len(accounts), len(months), extra or '无'))
for m in months:
    print(' ', m['monthKey'], m['snapshotDate'], len(m['records']), '条')

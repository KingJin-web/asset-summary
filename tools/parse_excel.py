# -*- coding: utf-8 -*-
"""从 Excel 余额记录抽取月度快照，生成 seed-blocks.json

用法：
    python tools/parse_excel.py <excel 路径>
    # 或先设置环境变量
    ASSET_EXCEL=<excel 路径> python tools/parse_excel.py

表格结构说明：把每个月盘点结果竖排堆叠，每块以「日期」行开头，
下面依次是 事由/金额（实际财产）、虚拟资产、信用卡等负债、剩余。
开头 A1:L21 区域是三个月的横向并排版，单独处理。
"""
import zipfile, xml.etree.ElementTree as ET, json, os, sys, datetime

M = '{http://schemas.openxmlformats.org/spreadsheetml/2006/main}'
SRC = sys.argv[1] if len(sys.argv) > 1 else os.environ.get('ASSET_EXCEL', '')
if not SRC:
    raise SystemExit('请指定 Excel 路径：python tools/parse_excel.py <路径>')
z = zipfile.ZipFile(SRC)
strings = []
for si in ET.fromstring(z.read('xl/sharedStrings.xml')):
    strings.append(''.join(t.text or '' for t in si.iter(M + 't')))
root = ET.fromstring(z.read('xl/worksheets/sheet1.xml'))


def colnum(ref):
    c = ''
    for ch in ref:
        if ch.isalpha():
            c += ch
        else:
            break
    n = 0
    for ch in c:
        n = n * 26 + ord(ch) - 64
    return n


grid = {}
for r in root.iter(M + 'row'):
    rn = int(r.get('r'))
    for c in r.iter(M + 'c'):
        t = c.get('t'); v = c.find(M + 'v'); isx = c.find(M + 'is')
        val = None
        if t == 's' and v is not None:
            val = strings[int(v.text)]
        elif t == 'inlineStr' and isx is not None:
            val = ''.join(x.text or '' for x in isx.iter(M + 't'))
        elif v is not None:
            val = v.text
        if c.find(M + 'f') is not None:
            val = '__F__'
        if val is not None and str(val).strip() != '':
            grid[(rn, colnum(c.get('r')))] = str(val).strip()
MAXROW = max(r for r, c in grid)


def g(r, c):
    return grid.get((r, c), '')


def num(s):
    if not s or s == '__F__':
        return None
    try:
        return round(float(s), 2)
    except ValueError:
        return None


LIAB = ('信用卡', '花呗', '借呗', '白条', '月付', '网贷')


def read_block(start, end, pcol, vcol):
    items, vitems = [], []
    for r in range(start, end + 1):
        label = g(r, pcol); val = num(g(r, pcol + 1))
        if label in ('剩余', '事由', '实际财产', '虚拟资产'):
            continue
        if val is None:
            continue
        if not label:
            items.append(['培训费补贴', val, 'ASSET'])
            continue
        liab = any(k in label for k in LIAB)
        items.append([label, abs(val) if liab else val, 'LIABILITY' if liab else 'ASSET'])
    if vcol:
        for r in range(max(1, start - 2), end + 1):
            label = g(r, vcol); val = num(g(r, vcol + 1))
            if not label or val is None:
                continue
            if label in ('虚拟资产', '事由', '实际财产'):
                continue
            vitems.append([label, val])
    return items, vitems


def is_date_cell(s):
    try:
        v = float(s)
    except ValueError:
        return False
    return 40000 < v < 60000


# 1) 开头横向区域：2025-09 在 D/E + F/G，2025-10 在 I/J + K/L
blocks = []
for date, pcol, vcol, note in [
    ('2025-09-01', 4, 6, None),
    ('2025-10-01', 9, 11, '原表该列日期写作 2025-11-01，与下方 11 月明细重复，导入时归入 2025-10'),
]:
    items, vitems = read_block(2, 21, pcol, vcol)
    blocks.append({'date': date, 'month': date[:7], 'items': items, 'virtual': vitems, 'note': note})

# 2) 竖向区域：自动识别日期行
starts = [r for r in range(22, MAXROW + 1)
          if is_date_cell(g(r, 1)) and g(r, 2) == '' and g(r, 3) == '']
print('date rows:', starts)
for i, r0 in enumerate(starts):
    d = (datetime.date(1899, 12, 30) + datetime.timedelta(days=int(float(g(r0, 1))))).isoformat()
    end = starts[i + 1] - 1 if i + 1 < len(starts) else MAXROW
    items, vitems = read_block(r0 + 1, end, 1, 3)
    blocks.append({'date': d, 'month': d[:7], 'items': items, 'virtual': vitems, 'note': None})
    print('  raw block row=%d %s items=%d' % (r0, d, len(items)))

# 3) 同月重复的取舍：保留当月最后一次盘点
by_month = {}
for b in blocks:
    m = b['month']
    if m not in by_month:
        by_month[m] = b
    else:
        prev = by_month[m]
        if b['date'] >= prev['date']:
            b['note'] = (prev['note'] + '；' if prev['note'] else '') + \
                        '同月有两次盘点（%s、%s），按月末口径取本次' % (prev['date'], b['date'])
            by_month[m] = b
        else:
            prev['note'] = (prev['note'] + '；' if prev['note'] else '') + \
                           '同月有两次盘点（%s、%s），按月末口径取本次' % (b['date'], prev['date'])

seed = []
print('---- 最终月份 ----')
for m in sorted(by_month):
    b = by_month[m]
    ta = sum(v for n, v, k in b['items'] if k == 'ASSET')
    tl = sum(v for n, v, k in b['items'] if k == 'LIABILITY')
    tv = sum(v for n, v in b['virtual'])
    seed.append(b)
    print(m, b['date'], 'items=%d' % len(b['items']), 'v=%d' % len(b['virtual']),
          'asset=%.2f' % ta, 'liab=%.2f' % tl, 'net=%.2f' % (ta - tl), 'virt=%.2f' % tv, b['note'] or '')

here = os.path.dirname(os.path.abspath(__file__))
with open(os.path.join(here, '..', 'seed-blocks.json'), 'w', encoding='utf-8') as f:
    json.dump(seed, f, ensure_ascii=False, indent=1)

#!/usr/bin/env python
"""Build the two-page picture guide for Quick sale on the phone (for shop attendants).

    python docs/tools/build-quick-sale-guide.py

Writes docs/ORBIXHQ-QUICK-SALE-GUIDE.docx (and .pdf when Microsoft Word is on this machine).
The words are in this file; the pictures are in docs/orbixhq-user-manual/quick-sale-guide/ and
come from an empty demo shop, never from a customer's system. The full explanation is
docs/orbixhq-user-manual/quick-sale.md: keep the two in step.

Requires: python-docx (pip install python-docx).
"""
import os
import re
import subprocess

from docx import Document
from docx.oxml import parse_xml
from docx.oxml.ns import qn
from docx.shared import Cm, Pt, RGBColor

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), '..', '..'))
PICS = os.path.join(ROOT, 'docs', 'orbixhq-user-manual', 'quick-sale-guide')
OUT = os.path.join(ROOT, 'docs', 'ORBIXHQ-QUICK-SALE-GUIDE.docx')
GREEN = RGBColor(0x0F, 0x76, 0x6E)
BORDER = ('<a:ln xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" w="9525">'
          '<a:solidFill><a:srgbClr val="B8C2CC"/></a:solidFill></a:ln>')

# picture, title, picture description, text
SALE = [
    ('1-start', '1. Start selling', 'A screen with the Start selling button',
     'Type the cash already in your drawer. Leave it empty if there is none. Tap **Start '
     'selling**. You do this once a day.'),
    ('2-find', '2. Find the item', 'Searching for an item by name',
     'Type part of the name, then tap the item. Or tap the green **scan** button and point the '
     'camera at the barcode.'),
    ('3-basket', '3. Check the basket', 'A basket with three items and the Charge button',
     'Repeat step 2 for each item. Tap **+** or **−** to change how many. When all is right, '
     'tap **Charge**.'),
    ('4-pay', '4. Take the money', 'The payment box showing the change',
     'Tap **Cash**, **Mobile money** or **Card**. For cash, type what the customer gave: the '
     'app shows the change. Tap **Complete sale**.'),
    ('5-receipt', '5. Give the receipt', 'The Sale complete screen',
     'Tap **Share receipt** to send it, for example by WhatsApp. On Android you can also print '
     'it. Then tap **New sale**.'),
    ('6-menu', '6. End of the day', 'The menu with Close my till',
     'Tap the three dots at the top, then **Close my till**. The next page shows how.'),
]
MORE = [
    ('a-signin', 'First time: sign in', 'The sign-in screen',
     'Type the username and password your manager gave you. Tap **Sign in**. If the app asks '
     'for a server address first, ask your manager for it.'),
    ('b-pin', 'First time: choose a PIN', 'The PIN screen',
     'Choose 4 to 6 numbers, tap **OK**, then type them again. The app asks for this PIN when '
     'you open it. Do not share it.'),
    ('c-close', 'Close my till', 'Counting the cash at the end of the day',
     'Count all the cash in the drawer, with the cash you started with. Type it, tap **Close '
     'till**, then **Close till** again to confirm.'),
]
PROBLEMS = [
    ('The app does not open on Quick sale', 'Tap **Operations**, then **Quick sale**.'),
    ('A yellow message says the connection dropped',
     'Tap **Try again**. The customer is not charged twice. Do not ring the sale again.'),
    ('The item has no price at this branch', 'Ask your manager to set the price.'),
    ('The app asks for an IMEI / serial number',
     'Type or scan the number of each unit you are selling, then tap **Done**.'),
    ('You want to give a discount',
     'Tap the item name, type the discount, tap **Save**. A big discount needs a supervisor '
     'to approve it on your phone.'),
    ('The customer has their own prices',
     'Tap **Change** next to Walk-in customer and choose the name.'),
    ('Your till shift from an earlier day is still open',
     'Tap **Close my till**, count the cash, then start selling.'),
    ('You cannot sell from this phone yet',
     'Read the reason under the message and tell your manager.'),
]


def rich(paragraph, text, size=11, color=None):
    """Write text with **bold** parts into a paragraph."""
    for part in re.split(r'(\*\*.+?\*\*)', text):
        bold = part.startswith('**')
        run = paragraph.add_run(part[2:-2] if bold else part)
        run.bold = bold
        run.font.size = Pt(size)
        if color is not None:
            run.font.color.rgb = color
    paragraph.paragraph_format.space_before = Pt(0)
    paragraph.paragraph_format.space_after = Pt(2)
    return paragraph


def heading(doc, text, size, level=1):
    h = doc.add_heading(level=level)
    run = h.add_run(text)
    run.font.name, run.font.size, run.font.color.rgb = 'Calibri', Pt(size), GREEN
    h.paragraph_format.space_before = Pt(4)
    h.paragraph_format.space_after = Pt(4)


def steps(doc, items, width_cm):
    """Three steps to a row: title, picture, text."""
    table = doc.add_table(rows=0, cols=3)
    for i in range(0, len(items), 3):
        row = table.add_row()
        for cell, (pic, title, alt, text) in zip(row.cells, items[i:i + 3]):
            rich(cell.paragraphs[0], f'**{title}**', 13, GREEN)
            shape = cell.add_paragraph().add_run().add_picture(
                os.path.join(PICS, pic + '.png'), width=Cm(width_cm))
            cell.paragraphs[-1].paragraph_format.space_after = Pt(3)
            shape._inline.docPr.set('descr', alt)
            pic_el = shape._inline.graphic.graphicData.find(qn('pic:pic'))
            pic_el.find(qn('pic:spPr')).append(parse_xml(BORDER))
            rich(cell.add_paragraph(), text).paragraph_format.space_after = Pt(8)


def main():
    doc = Document()
    s = doc.sections[0]
    s.page_width, s.page_height = Cm(21), Cm(29.7)
    s.left_margin = s.right_margin = Cm(1.5)
    s.top_margin = s.bottom_margin = Cm(1.2)
    doc.styles['Normal'].font.name = 'Calibri'
    doc.core_properties.title = 'Quick sale on your phone'
    doc.core_properties.author = 'Orbix'

    heading(doc, 'Quick sale on your phone', 22)
    rich(doc.add_paragraph(), 'How to sell with the app, in six steps. Your phone needs internet '
                              'for every sale.', 12)
    steps(doc, SALE, 5.5)
    doc.add_page_break()

    heading(doc, 'First time, and end of the day', 18)
    steps(doc, MORE, 5.5)
    heading(doc, 'If something happens', 18)
    table = doc.add_table(rows=0, cols=2)
    table.style = 'Table Grid'
    for i, (seen, todo) in enumerate([('**What you see**', '**What to do**')] + PROBLEMS):
        cells = table.add_row().cells
        rich(cells[0].paragraphs[0], seen)
        rich(cells[1].paragraphs[0], todo)
        cells[0].width, cells[1].width = Cm(6.5), Cm(11.5)
        if i == 0:
            repeat = parse_xml('<w:tblHeader xmlns:w="http://schemas.openxmlformats.org/'
                               'wordprocessingml/2006/main"/>')
            table.rows[0]._tr.get_or_add_trPr().append(repeat)
    note = rich(doc.add_paragraph(),
                '**Use the main till, not the phone, for:** returning goods, selling on credit, '
                'one sale paid in two ways, offers, points and gift vouchers, medicines that '
                'need a prescription, and any sale that needs a fiscal (EFD) receipt. The phone '
                'receipt is not a fiscal receipt.')
    note.paragraph_format.space_before = Pt(8)

    doc.save(OUT)
    print('Wrote', OUT)
    try:
        subprocess.run(['powershell', '-NoProfile', '-ExecutionPolicy', 'Bypass', '-File',
                        os.path.join(ROOT, 'docs', 'tools', 'docx2pdf.ps1'), OUT], check=True)
    except (OSError, subprocess.CalledProcessError):
        print('No PDF: Microsoft Word is not available here.')


if __name__ == '__main__':
    main()

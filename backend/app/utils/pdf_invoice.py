import csv
import io
from reportlab.lib import colors
from reportlab.lib.pagesizes import A4
from reportlab.lib.units import mm
from reportlab.platypus import Paragraph, SimpleDocTemplate, Spacer, Table, TableStyle
from reportlab.lib.styles import getSampleStyleSheet


def build_invoice_pdf(bill_dict: dict, shop_dict: dict) -> bytes:
    buffer = io.BytesIO()
    doc = SimpleDocTemplate(
        buffer,
        pagesize=A4,
        rightMargin=15 * mm,
        leftMargin=15 * mm,
        topMargin=15 * mm,
        bottomMargin=15 * mm,
    )
    styles = getSampleStyleSheet()
    elements = []

    shop_name = shop_dict.get("shop_name", "RetailPro Mart")
    currency = shop_dict.get("currency_symbol", "Rs.")
    if currency == "₹":
        currency = "INR "

    elements.append(Paragraph(f"<b>{shop_name}</b>", styles["Title"]))
    if shop_dict.get("address"):
        elements.append(Paragraph(shop_dict["address"], styles["Normal"]))
    contact_parts = []
    if shop_dict.get("phone"):
        contact_parts.append(f"Phone: {shop_dict['phone']}")
    if shop_dict.get("gstin"):
        contact_parts.append(f"GSTIN: {shop_dict['gstin']}")
    if contact_parts:
        elements.append(Paragraph(" | ".join(contact_parts), styles["Normal"]))

    elements.append(Spacer(1, 8))
    elements.append(Paragraph(f"<b>TAX INVOICE: {bill_dict['invoice_number']}</b>", styles["Heading2"]))
    elements.append(Paragraph(f"Date: {bill_dict.get('billed_at', '')}", styles["Normal"]))
    elements.append(
        Paragraph(
            f"Customer: {bill_dict.get('customer_name', 'Walk-in Customer')}"
            + (f" ({bill_dict['customer_phone']})" if bill_dict.get("customer_phone") else ""),
            styles["Normal"],
        )
    )
    elements.append(Paragraph(f"Payment Method: {bill_dict.get('payment_method', 'CASH')}", styles["Normal"]))
    elements.append(Spacer(1, 10))

    table_data = [["#", "Item", "Qty", "Rate", "GST", "Amount"]]
    for idx, item in enumerate(bill_dict.get("items", []), start=1):
        table_data.append(
            [
                str(idx),
                item["product_name"],
                str(item["quantity"]),
                f"{currency}{item['unit_price']:.2f}",
                f"{currency}{item['gst_amount']:.2f} ({item['gst_percent']:.0f}%)",
                f"{currency}{item['line_total']:.2f}",
            ]
        )

    table = Table(table_data, colWidths=[10 * mm, 68 * mm, 16 * mm, 28 * mm, 30 * mm, 28 * mm])
    table.setStyle(
        TableStyle(
            [
                ("BACKGROUND", (0, 0), (-1, 0), colors.HexColor("#1565C0")),
                ("TEXTCOLOR", (0, 0), (-1, 0), colors.white),
                ("FONTNAME", (0, 0), (-1, 0), "Helvetica-Bold"),
                ("GRID", (0, 0), (-1, -1), 0.5, colors.grey),
                ("ALIGN", (2, 1), (-1, -1), "RIGHT"),
                ("ROWBACKGROUNDS", (0, 1), (-1, -1), [colors.white, colors.HexColor("#F5F7FA")]),
            ]
        )
    )
    elements.append(table)
    elements.append(Spacer(1, 12))

    summary_rows = [
        ["Subtotal", f"{currency}{bill_dict['subtotal']:.2f}"],
        ["Discount", f"- {currency}{bill_dict['discount_amount']:.2f}"],
        ["Total GST", f"{currency}{bill_dict['gst_amount']:.2f}"],
        ["Grand Total", f"{currency}{bill_dict['total_amount']:.2f}"],
    ]
    summary_table = Table(summary_rows, colWidths=[140 * mm, 40 * mm])
    summary_table.setStyle(
        TableStyle(
            [
                ("ALIGN", (0, 0), (0, -1), "RIGHT"),
                ("ALIGN", (1, 0), (1, -1), "RIGHT"),
                ("FONTNAME", (0, -1), (-1, -1), "Helvetica-Bold"),
                ("LINEABOVE", (0, -1), (-1, -1), 1, colors.black),
            ]
        )
    )
    elements.append(summary_table)
    elements.append(Spacer(1, 14))

    footer = shop_dict.get("receipt_footer") or "Thank you for shopping with us!"
    elements.append(Paragraph(footer, styles["Italic"]))

    doc.build(elements)
    return buffer.getvalue()


def build_sales_report_csv(bills: list) -> str:
    output = io.StringIO()
    writer = csv.writer(output)
    writer.writerow(
        [
            "Invoice Number",
            "Date",
            "Customer",
            "Payment Method",
            "Subtotal",
            "Discount",
            "GST",
            "Total Amount",
        ]
    )
    for b in bills:
        writer.writerow(
            [
                b.get("invoice_number"),
                b.get("billed_at"),
                b.get("customer_name"),
                b.get("payment_method"),
                f"{b.get('subtotal', 0):.2f}",
                f"{b.get('discount_amount', 0):.2f}",
                f"{b.get('gst_amount', 0):.2f}",
                f"{b.get('total_amount', 0):.2f}",
            ]
        )
    return output.getvalue()


def build_sales_report_pdf(bills: list, summary: dict, shop_dict: dict) -> bytes:
    buffer = io.BytesIO()
    doc = SimpleDocTemplate(buffer, pagesize=A4, rightMargin=14 * mm, leftMargin=14 * mm)
    styles = getSampleStyleSheet()
    elements = [
        Paragraph(f"<b>{shop_dict.get('shop_name', 'RetailPro')} - Sales Report</b>", styles["Title"]),
        Paragraph(
            f"Bills: {summary.get('bill_count', 0)} | Revenue: INR {summary.get('total_revenue', 0):.2f} | "
            f"Profit: INR {summary.get('total_profit', 0):.2f}",
            styles["Normal"],
        ),
        Spacer(1, 10),
    ]
    rows = [["Invoice #", "Date", "Customer", "Method", "Total (INR)"]]
    for b in bills[:200]:
        rows.append(
            [
                b.get("invoice_number", ""),
                (b.get("billed_at") or "")[:10],
                b.get("customer_name", "Walk-in"),
                b.get("payment_method", "CASH"),
                f"{b.get('total_amount', 0):.2f}",
            ]
        )
    t = Table(rows, colWidths=[38 * mm, 28 * mm, 52 * mm, 26 * mm, 34 * mm])
    t.setStyle(
        TableStyle(
            [
                ("BACKGROUND", (0, 0), (-1, 0), colors.HexColor("#1565C0")),
                ("TEXTCOLOR", (0, 0), (-1, 0), colors.white),
                ("FONTNAME", (0, 0), (-1, 0), "Helvetica-Bold"),
                ("GRID", (0, 0), (-1, -1), 0.5, colors.grey),
                ("ALIGN", (-1, 1), (-1, -1), "RIGHT"),
            ]
        )
    )
    elements.append(t)
    doc.build(elements)
    return buffer.getvalue()

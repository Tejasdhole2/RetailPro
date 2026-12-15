from collections import defaultdict
from datetime import datetime, timedelta, timezone
from flask import Blueprint, Response, request
from sqlalchemy import func
from sqlalchemy.orm import joinedload, selectinload
from ..extensions import db
from ..models import (
    Bill,
    BillItem,
    Customer,
    Expense,
    Payment,
    Product,
    Purchase,
    SalesReturn,
    ShopSettings,
    Warranty,
)
from ..utils.auth import auth_required, current_shop_id
from ..utils.pdf_invoice import build_sales_report_csv, build_sales_report_pdf
from ..utils.responses import error_response, parse_date_str, success_response

analytics_bp = Blueprint("analytics", __name__)
reports_bp = Blueprint("reports", __name__)


def _parse_dates():
    start_date = parse_date_str(request.args.get("start_date"), "start_date")
    end_date = parse_date_str(request.args.get("end_date"), "end_date")
    return start_date, end_date


def _apply_date_filters(query, start_date: str | None, end_date: str | None):
    if start_date:
        query = query.filter(Bill.billed_at >= f"{start_date} 00:00:00")
    if end_date:
        query = query.filter(Bill.billed_at <= f"{end_date} 23:59:59")
    return query


@analytics_bp.get("/dashboard")
@auth_required
def dashboard():
    shop_id = current_shop_id()
    now_utc = datetime.now(timezone.utc).replace(tzinfo=None)
    today_start = now_utc.replace(hour=0, minute=0, second=0, microsecond=0)

    today_bill_agg = (
        db.session.query(
            func.count(Bill.id).label("cnt"),
            func.coalesce(func.sum(Bill.total_amount), 0).label("gross"),
            func.coalesce(func.sum(Bill.gst_amount), 0).label("gst"),
        )
        .filter(Bill.shop_id == shop_id, Bill.billed_at >= today_start)
        .first()
    )
    today_sales = round(float(today_bill_agg.gross or 0), 2)
    today_bills_count = int(today_bill_agg.cnt or 0)
    today_net = float(today_bill_agg.gross or 0) - float(today_bill_agg.gst or 0)
    today_cogs = float(
        db.session.query(func.coalesce(func.sum(BillItem.purchase_price_snapshot * BillItem.quantity), 0))
        .join(Bill, Bill.id == BillItem.bill_id)
        .filter(Bill.shop_id == shop_id, Bill.billed_at >= today_start)
        .scalar()
        or 0
    )
    today_profit = round(today_net - today_cogs, 2)

    all_bill_agg = (
        db.session.query(
            func.count(Bill.id).label("cnt"),
            func.coalesce(func.sum(Bill.total_amount), 0).label("gross"),
            func.coalesce(func.sum(Bill.gst_amount), 0).label("gst"),
        )
        .filter(Bill.shop_id == shop_id)
        .first()
    )
    all_bills_total = float(all_bill_agg.gross or 0)
    total_bills_count = int(all_bill_agg.cnt or 0)
    all_net_rev = all_bills_total - float(all_bill_agg.gst or 0)
    all_cogs = float(
        db.session.query(func.coalesce(func.sum(BillItem.purchase_price_snapshot * BillItem.quantity), 0))
        .join(Bill, Bill.id == BillItem.bill_id)
        .filter(Bill.shop_id == shop_id)
        .scalar()
        or 0
    )
    total_profit = round(all_net_rev - all_cogs, 2)

    outstanding_payments = (
        db.session.query(func.coalesce(func.sum(Customer.outstanding_balance), 0))
        .filter(Customer.shop_id == shop_id, Customer.is_active.is_(True))
        .scalar()
    )

    today_expenses = (
        db.session.query(func.coalesce(func.sum(Expense.amount), 0))
        .filter(Expense.shop_id == shop_id, Expense.expense_date >= today_start)
        .scalar()
    )

    soon_cutoff = now_utc + timedelta(days=30)
    expiring_warranties_count = (
        Warranty.query.filter(
            Warranty.shop_id == shop_id,
            Warranty.status == "ACTIVE",
            Warranty.expiry_date >= now_utc,
            Warranty.expiry_date <= soon_cutoff,
        ).count()
    )

    active_products = (
        Product.query.options(joinedload(Product.category), joinedload(Product.supplier))
        .filter(Product.shop_id == shop_id, Product.is_active.is_(True))
        .all()
    )
    total_products = len(active_products)
    available_stock = sum(p.quantity for p in active_products)
    out_of_stock_count = sum(1 for p in active_products if p.quantity <= 0)
    low_stock_products = [
        p.to_dict() for p in active_products if p.quantity <= p.low_stock_threshold
    ]
    low_stock_products.sort(key=lambda x: x["quantity"])

    best_selling_rows = (
        db.session.query(
            BillItem.product_id,
            BillItem.product_name_snapshot,
            func.sum(BillItem.quantity).label("total_qty"),
            func.sum(BillItem.line_total).label("total_rev"),
        )
        .join(Bill, Bill.id == BillItem.bill_id)
        .filter(Bill.shop_id == shop_id)
        .group_by(BillItem.product_id, BillItem.product_name_snapshot)
        .order_by(func.sum(BillItem.quantity).desc())
        .limit(5)
        .all()
    )
    best_selling = [
        {
            "product_id": r.product_id,
            "product_name": r.product_name_snapshot,
            "units_sold": int(r.total_qty or 0),
            "revenue": round(float(r.total_rev or 0), 2),
        }
        for r in best_selling_rows
    ]

    # Weekly (last 7 days) & Monthly (last 6 months) sales overview series
    week_start = today_start - timedelta(days=6)
    weekly_rows = (
        db.session.query(Bill.billed_at, Bill.total_amount)
        .filter(Bill.shop_id == shop_id, Bill.billed_at >= week_start)
        .all()
    )
    day_totals = defaultdict(float)
    day_counts = defaultdict(int)
    for billed_at, total_amount in weekly_rows:
        day_key = billed_at.strftime("%Y-%m-%d")
        day_totals[day_key] += float(total_amount)
        day_counts[day_key] += 1
    weekly_series = []
    for i in range(6, -1, -1):
        dt = today_start - timedelta(days=i)
        key = dt.strftime("%Y-%m-%d")
        weekly_series.append(
            {"label": dt.strftime("%d %b"), "revenue": round(day_totals[key], 2), "bill_count": day_counts[key]}
        )

    month_cutoff = today_start - timedelta(days=180)
    month_rows = (
        db.session.query(Bill.billed_at, Bill.total_amount)
        .filter(Bill.shop_id == shop_id, Bill.billed_at >= month_cutoff)
        .all()
    )
    month_totals = defaultdict(float)
    month_counts = defaultdict(int)
    for billed_at, total_amount in month_rows:
        month_key = billed_at.strftime("%Y-%m")
        month_totals[month_key] += float(total_amount)
        month_counts[month_key] += 1
    monthly_series = [
        {"label": k, "revenue": round(v, 2), "bill_count": month_counts[k]}
        for k, v in sorted(month_totals.items())
    ]

    recent_bills = (
        Bill.query.options(
            joinedload(Bill.customer),
            joinedload(Bill.user),
            selectinload(Bill.payments),
            selectinload(Bill.items),
        )
        .filter(Bill.shop_id == shop_id)
        .order_by(Bill.billed_at.desc(), Bill.id.desc())
        .limit(8)
        .all()
    )

    settings = ShopSettings.query.filter_by(shop_id=shop_id).first()

    return success_response(
        {
            "shop_name": settings.shop_name if settings else "RetailPro Electricals",
            "today_sales": today_sales,
            "today_profit": today_profit,
            "today_expenses": round(float(today_expenses or 0), 2),
            "today_bills_count": today_bills_count,
            "total_revenue": round(float(all_bills_total or 0), 2),
            "total_profit": total_profit,
            "total_bills_count": int(total_bills_count),
            "outstanding_payments": round(float(outstanding_payments or 0), 2),
            "expiring_warranties_count": expiring_warranties_count,
            "total_products": total_products,
            "available_stock": available_stock,
            "low_stock_count": len(low_stock_products),
            "out_of_stock_count": out_of_stock_count,
            "low_stock_alerts": low_stock_products[:10],
            "best_selling_products": best_selling,
            "recent_transactions": [b.to_dict() for b in recent_bills],
            "weekly_series": weekly_series,
            "monthly_series": monthly_series,
        }
    )


def _build_sales_analytics(shop_id: int, period: str, start_date: str | None, end_date: str | None):
    rows = (
        _apply_date_filters(
            db.session.query(Bill.billed_at, Bill.total_amount, Bill.gst_amount, Bill.discount_amount)
            .filter(Bill.shop_id == shop_id),
            start_date,
            end_date,
        )
        .order_by(Bill.billed_at.asc())
        .all()
    )

    total_revenue = round(sum(float(r.total_amount) for r in rows), 2)
    total_gst = round(sum(float(r.gst_amount) for r in rows), 2)
    total_discount = round(sum(float(r.discount_amount) for r in rows), 2)

    buckets = defaultdict(lambda: {"revenue": 0.0, "bills": 0})
    for r in rows:
        dt = r.billed_at
        if period == "weekly":
            iso = dt.isocalendar()
            label = f"{iso[0]}-W{iso[1]:02d}"
        elif period == "monthly":
            label = dt.strftime("%Y-%m")
        elif period == "yearly":
            label = dt.strftime("%Y")
        else:
            label = dt.strftime("%Y-%m-%d")
        buckets[label]["revenue"] = round(buckets[label]["revenue"] + float(r.total_amount), 2)
        buckets[label]["bills"] += 1

    series = [
        {"label": k, "revenue": v["revenue"], "bill_count": v["bills"]}
        for k, v in sorted(buckets.items())
    ]

    pay_query = (
        db.session.query(Payment.payment_method, func.coalesce(func.sum(Payment.amount), 0).label("amt"))
        .join(Bill, Bill.id == Payment.bill_id)
        .filter(Bill.shop_id == shop_id)
    )
    if start_date:
        pay_query = pay_query.filter(Bill.billed_at >= f"{start_date} 00:00:00")
    if end_date:
        pay_query = pay_query.filter(Bill.billed_at <= f"{end_date} 23:59:59")
    pay_rows = pay_query.group_by(Payment.payment_method).order_by(Payment.payment_method.asc()).all()

    payment_breakdown = [
        {"method": r.payment_method, "amount": round(float(r.amt or 0), 2)}
        for r in pay_rows
    ]

    return success_response(
        {
            "period": period,
            "bill_count": len(rows),
            "total_revenue": total_revenue,
            "total_gst": total_gst,
            "total_discount": total_discount,
            "series": series,
            "payment_breakdown": payment_breakdown,
        }
    )


@analytics_bp.get("/sales")
@auth_required
def sales_analytics():
    shop_id = current_shop_id()
    period = (request.args.get("period") or "daily").strip().lower()
    try:
        start_date, end_date = _parse_dates()
    except ValueError as ex:
        return error_response(str(ex), 400)
    return _build_sales_analytics(shop_id, period, start_date, end_date)


@analytics_bp.get("/products")
@auth_required
def product_analytics():
    shop_id = current_shop_id()
    try:
        start_date, end_date = _parse_dates()
    except ValueError as ex:
        return error_response(str(ex), 400)

    item_query = (
        db.session.query(
            BillItem.product_id,
            func.sum(BillItem.quantity).label("units_sold"),
            func.sum(BillItem.line_total).label("revenue"),
        )
        .join(Bill, Bill.id == BillItem.bill_id)
        .filter(Bill.shop_id == shop_id)
    )

    if start_date:
        item_query = item_query.filter(Bill.billed_at >= f"{start_date} 00:00:00")
    if end_date:
        item_query = item_query.filter(Bill.billed_at <= f"{end_date} 23:59:59")

    sold_rows = item_query.group_by(BillItem.product_id).all()
    sold_map = {
        r.product_id: {
            "units_sold": int(r.units_sold or 0),
            "revenue": round(float(r.revenue or 0), 2),
        }
        for r in sold_rows
    }

    products = Product.query.filter(Product.shop_id == shop_id, Product.is_active.is_(True)).all()
    enriched = []
    total_cost_valuation = 0.0
    total_retail_valuation = 0.0

    for p in products:
        stats = sold_map.get(p.id, {"units_sold": 0, "revenue": 0.0})
        cost_val = float(p.purchase_price) * p.quantity
        retail_val = float(p.selling_price) * p.quantity
        total_cost_valuation += cost_val
        total_retail_valuation += retail_val
        enriched.append(
            {
                "product_id": p.id,
                "name": p.name,
                "barcode": p.barcode,
                "stock": p.quantity,
                "units_sold": stats["units_sold"],
                "revenue": stats["revenue"],
                "stock_cost_value": round(cost_val, 2),
                "stock_retail_value": round(retail_val, 2),
            }
        )

    best_selling = sorted(enriched, key=lambda x: x["units_sold"], reverse=True)[:10]
    slow_moving = sorted(enriched, key=lambda x: (x["units_sold"], -x["stock"]))[:10]

    return success_response(
        {
            "best_selling": best_selling,
            "slow_moving": slow_moving,
            "inventory_valuation": {
                "total_products": len(products),
                "total_units": sum(p.quantity for p in products),
                "total_cost_value": round(total_cost_valuation, 2),
                "total_retail_value": round(total_retail_valuation, 2),
                "potential_profit": round(total_retail_valuation - total_cost_valuation, 2),
            },
        }
    )


@analytics_bp.get("/profit")
@auth_required
def profit_analytics():
    shop_id = current_shop_id()
    try:
        start_date, end_date = _parse_dates()
    except ValueError as ex:
        return error_response(str(ex), 400)

    query = _apply_date_filters(
        Bill.query.options(selectinload(Bill.items)).filter(Bill.shop_id == shop_id),
        start_date,
        end_date,
    )
    bills = query.order_by(Bill.billed_at.asc()).all()

    exp_query = db.session.query(func.coalesce(func.sum(Expense.amount), 0)).filter(Expense.shop_id == shop_id)
    if start_date:
        exp_query = exp_query.filter(Expense.expense_date >= f"{start_date} 00:00:00")
    if end_date:
        exp_query = exp_query.filter(Expense.expense_date <= f"{end_date} 23:59:59")
    total_expenses = round(float(exp_query.scalar() or 0), 2)

    ret_query = db.session.query(func.coalesce(func.sum(SalesReturn.refund_amount), 0)).filter(
        SalesReturn.shop_id == shop_id, SalesReturn.return_type == "REFUND"
    )
    if start_date:
        ret_query = ret_query.filter(SalesReturn.returned_at >= f"{start_date} 00:00:00")
    if end_date:
        ret_query = ret_query.filter(SalesReturn.returned_at <= f"{end_date} 23:59:59")
    total_returns_refund = round(float(ret_query.scalar() or 0), 2)

    total_revenue = 0.0
    total_cogs = 0.0
    daily_buckets = defaultdict(lambda: {"revenue": 0.0, "cost": 0.0, "profit": 0.0})

    for bill in bills:
        bill_rev = float(bill.total_amount) - float(bill.gst_amount)
        bill_cost = sum(
            float(item.purchase_price_snapshot) * item.quantity for item in bill.items
        )
        bill_profit = bill_rev - bill_cost

        total_revenue += bill_rev
        total_cogs += bill_cost

        day = bill.billed_at.strftime("%Y-%m-%d")
        daily_buckets[day]["revenue"] = round(daily_buckets[day]["revenue"] + bill_rev, 2)
        daily_buckets[day]["cost"] = round(daily_buckets[day]["cost"] + bill_cost, 2)
        daily_buckets[day]["profit"] = round(daily_buckets[day]["profit"] + bill_profit, 2)

    total_profit = round(total_revenue - total_cogs, 2)
    net_profit_after_expenses = round(total_profit - total_expenses - total_returns_refund, 2)
    margin_percent = round((total_profit / total_revenue) * 100, 2) if total_revenue > 0 else 0.0

    return success_response(
        {
            "bill_count": len(bills),
            "net_sales_excluding_gst": round(total_revenue, 2),
            "total_cogs": round(total_cogs, 2),
            "total_profit": total_profit,
            "total_expenses": total_expenses,
            "total_returns_refund": total_returns_refund,
            "net_profit_after_expenses": net_profit_after_expenses,
            "profit_margin_percent": margin_percent,
            "series": [{"date": k, **v} for k, v in sorted(daily_buckets.items())],
        }
    )


@analytics_bp.get("/export")
@auth_required
def export_report():
    shop_id = current_shop_id()
    fmt = (request.args.get("format") or "csv").strip().lower()
    try:
        start_date, end_date = _parse_dates()
    except ValueError as ex:
        return error_response(str(ex), 400)

    query = _apply_date_filters(
        Bill.query.options(
            joinedload(Bill.customer),
            joinedload(Bill.user),
            selectinload(Bill.payments),
            selectinload(Bill.items),
        ).filter(Bill.shop_id == shop_id),
        start_date,
        end_date,
    )
    bills = query.order_by(Bill.billed_at.desc()).all()
    bill_dicts = [b.to_dict() for b in bills]

    if fmt == "pdf":
        total_rev = sum(float(b.total_amount) for b in bills)
        total_cogs = sum(
            float(item.purchase_price_snapshot) * item.quantity
            for b in bills
            for item in b.items
        )
        net_rev = sum(float(b.total_amount) - float(b.gst_amount) for b in bills)
        settings = ShopSettings.query.filter_by(shop_id=shop_id).first()
        shop_dict = settings.to_dict() if settings else {"shop_name": "RetailPro Electricals"}
        pdf_bytes = build_sales_report_pdf(
            bill_dicts,
            {
                "bill_count": len(bills),
                "total_revenue": round(total_rev, 2),
                "total_profit": round(net_rev - total_cogs, 2),
            },
            shop_dict,
        )
        return Response(
            pdf_bytes,
            mimetype="application/pdf",
            headers={"Content-Disposition": "attachment; filename=retailpro_sales_report.pdf"},
        )

    csv_data = build_sales_report_csv(bill_dicts)
    return Response(
        csv_data,
        mimetype="text/csv",
        headers={"Content-Disposition": "attachment; filename=retailpro_sales_report.csv"},
    )


@analytics_bp.get("/summary")
@reports_bp.get("/summary")
@auth_required
def comprehensive_report_summary():
    shop_id = current_shop_id()
    try:
        start_date, end_date = _parse_dates()
    except ValueError as ex:
        return error_response(str(ex), 400)

    bill_agg = _apply_date_filters(
        db.session.query(
            func.coalesce(func.sum(Bill.gst_amount), 0).label("gst"),
            func.coalesce(func.sum(Bill.total_amount), 0).label("total"),
        ).filter(Bill.shop_id == shop_id),
        start_date,
        end_date,
    ).first()
    gst_collected = round(float(bill_agg.gst or 0), 2)
    taxable_sales = round(float(bill_agg.total or 0) - float(bill_agg.gst or 0), 2)

    purchases_q = db.session.query(
        func.count(Purchase.id).label("cnt"),
        func.coalesce(func.sum(Purchase.total_amount), 0).label("amt"),
    ).filter(Purchase.shop_id == shop_id)
    if start_date:
        purchases_q = purchases_q.filter(Purchase.purchase_date >= f"{start_date} 00:00:00")
    if end_date:
        purchases_q = purchases_q.filter(Purchase.purchase_date <= f"{end_date} 23:59:59")
    purchase_agg = purchases_q.first()
    purchase_orders = int(purchase_agg.cnt or 0)
    total_purchases = round(float(purchase_agg.amt or 0), 2)

    exp_q = db.session.query(func.coalesce(func.sum(Expense.amount), 0)).filter(Expense.shop_id == shop_id)
    if start_date:
        exp_q = exp_q.filter(Expense.expense_date >= f"{start_date} 00:00:00")
    if end_date:
        exp_q = exp_q.filter(Expense.expense_date <= f"{end_date} 23:59:59")
    total_expenses = round(float(exp_q.scalar() or 0), 2)

    low_stock_count = Product.query.filter(
        Product.shop_id == shop_id,
        Product.is_active.is_(True),
        Product.quantity > 0,
        Product.quantity <= Product.low_stock_threshold,
    ).count()
    out_of_stock_count = Product.query.filter(
        Product.shop_id == shop_id, Product.is_active.is_(True), Product.quantity <= 0
    ).count()

    top_customers = (
        Customer.query.filter(Customer.shop_id == shop_id, Customer.is_active.is_(True))
        .order_by(Customer.total_purchases.desc())
        .limit(5)
        .all()
    )

    return success_response(
        {
            "gst_summary": {"taxable_sales": taxable_sales, "gst_collected": gst_collected},
            "purchase_summary": {"purchase_orders": purchase_orders, "total_purchases": total_purchases},
            "expense_summary": {"total_expenses": total_expenses},
            "stock_summary": {"low_stock_count": low_stock_count, "out_of_stock_count": out_of_stock_count},
            "top_customers": [
                {"id": c.id, "name": c.name, "phone": c.phone, "total_purchases": float(c.total_purchases), "outstanding": float(c.outstanding_balance or 0)}
                for c in top_customers
            ],
        }
    )


@reports_bp.get("/daily")
@auth_required
def reports_daily():
    try:
        start_date, end_date = _parse_dates()
    except ValueError as ex:
        return error_response(str(ex), 400)
    return _build_sales_analytics(current_shop_id(), "daily", start_date, end_date)


@reports_bp.get("/monthly")
@auth_required
def reports_monthly():
    try:
        start_date, end_date = _parse_dates()
    except ValueError as ex:
        return error_response(str(ex), 400)
    return _build_sales_analytics(current_shop_id(), "monthly", start_date, end_date)


@reports_bp.get("/profit")
@auth_required
def reports_profit():
    return profit_analytics()

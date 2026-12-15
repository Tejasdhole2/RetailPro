import os
from app import create_app, seed_shop_defaults
from app.extensions import db
from app.models import Role, Shop, User
from app.utils.passwords import hash_password


def seed_initial_users():
    app = create_app()
    with app.app_context():
        shop = Shop.query.filter_by(id=1).first()
        if not shop:
            shop = Shop(id=1, name="RetailPro Electricals", tagline="Switches, Wiring, Lighting & Electrical Supplies")
            db.session.add(shop)
            db.session.flush()

        seed_shop_defaults(shop)
        admin_role = Role.query.filter_by(name="admin").first()
        staff_role = Role.query.filter_by(name="staff").first()

        admin_username = os.environ.get("SEED_ADMIN_USERNAME", "admin")
        admin_password = os.environ.get("SEED_ADMIN_PASSWORD")
        if admin_password and not User.query.filter_by(username=admin_username).first():
            db.session.add(
                User(
                    shop_id=shop.id,
                    role_id=admin_role.id,
                    username=admin_username,
                    full_name="Store Administrator",
                    email="admin@retailpro.local",
                    password_hash=hash_password(admin_password),
                    is_active=True,
                )
            )
            print(f"Created admin user: {admin_username}")

        staff_username = os.environ.get("SEED_STAFF_USERNAME", "staff")
        staff_password = os.environ.get("SEED_STAFF_PASSWORD")
        if staff_password and not User.query.filter_by(username=staff_username).first():
            db.session.add(
                User(
                    shop_id=shop.id,
                    role_id=staff_role.id,
                    username=staff_username,
                    full_name="Counter Cashier",
                    email="staff@retailpro.local",
                    password_hash=hash_password(staff_password),
                    is_active=True,
                )
            )
            print(f"Created staff user: {staff_username}")

        db.session.commit()
        print("Database seed verification complete.")


if __name__ == "__main__":
    seed_initial_users()

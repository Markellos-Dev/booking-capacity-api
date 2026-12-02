"""Run while the API is listening on localhost:8080."""
from datetime import datetime, timedelta, timezone
from client import request

session = request("POST", "/api/sessions", {
    "title": "Portfolio demo: one place",
    "startsAt": (datetime.now(timezone.utc) + timedelta(days=1)).isoformat(),
    "capacity": 1,
})
path = "/api/sessions/" + session["id"] + "/bookings"
member = request("POST", path, user="member")
admin = request("POST", path)
assert member["status"] == "CONFIRMED"
assert admin["status"] == "WAITLISTED"
assert request("POST", path, user="member")["id"] == member["id"]
request("DELETE", "/api/bookings/" + member["id"], user="member")
assert request("POST", path)["status"] == "CONFIRMED"
print("PASS: capacity, waiting list, duplicate request and cancellation promotion")

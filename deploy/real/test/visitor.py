"""TEST ONLY (T424). One person in front of the real address, with a browser that checks the certificate.

  python3 visitor.py <step>      enter: signs in, changes the password, makes a chantier, gives a photo.      look: signs in again, the chantier and the photo are there.
Variables: HYDRA_URL, WHO, FIRST (the password of the file), OWN (the new one), MEMORY (a folder), SSL_CERT_FILE.
"""
import http.cookiejar
import json
import os
import sys
import urllib.error
import urllib.request
import uuid

URL, MEMORY = os.environ["HYDRA_URL"], os.environ["MEMORY"]
jar = http.cookiejar.CookieJar()
browser = urllib.request.build_opener(urllib.request.ProxyHandler({}), urllib.request.HTTPCookieProcessor(jar))


def call(path, body=None, kind="application/json"):
    token = next((c.value for c in jar if c.name == "XSRF-TOKEN"), "")
    headers = {"X-XSRF-TOKEN": token, "Origin": URL, **({"Content-Type": kind} if body is not None else {})}
    with browser.open(urllib.request.Request(URL + path, data=body, headers=headers), timeout=60) as answer:
        return answer.read()


def sign_in(password):
    call("/api/auth/password-policy")  # gives the first cookie
    call("/api/auth/login", json.dumps({"email": os.environ["WHO"], "password": password}).encode())


assert b"<app-root" in call("/projects"), "the application is not served"
if sys.argv[1] == "enter":
    sign_in(os.environ["FIRST"])
    call("/api/auth/change-password", json.dumps({"oldPassword": os.environ["FIRST"], "newPassword": os.environ["OWN"]}).encode())
    site = json.loads(call("/api/projects", json.dumps({"name": "Chantier inventé", "code": "INV-1"}).encode()))["id"]
    folders = json.loads(call(f"/api/projects/{site}/folders"))
    folder = (folders if isinstance(folders, list) else folders["content"])[0]["id"]
    photo, b = b"\x89PNG\r\n\x1a\n" + os.urandom(200_000), uuid.uuid4().hex
    fields = "".join(f'--{b}\r\nContent-Disposition: form-data; name="{k}"\r\n\r\n{v}\r\n' for k, v in {"title": "Photo inventee", "docType": "PHOTO"}.items())
    body = (fields + f'--{b}\r\nContent-Disposition: form-data; name="file"; filename="photo.png"\r\nContent-Type: image/png\r\n\r\n').encode() + photo + f"\r\n--{b}--\r\n".encode()
    document = json.loads(call(f"/api/projects/{site}/folders/{folder}/documents/upload", body, f"multipart/form-data; boundary={b}"))["id"]
    revision = json.loads(call(f"/api/documents/{document}/revisions"))[0]["id"]
    open(f"{MEMORY}/photo", "wb").write(photo)
    open(f"{MEMORY}/address", "w").write(f"/api/documents/{document}/revisions/{revision}/download")
    try:  # the password of the file is dead once it was changed, also after an update
        sign_in(os.environ["FIRST"])
        sys.exit("the first password still opens")
    except urllib.error.HTTPError as refused:
        assert refused.code in (400, 401, 403), refused.code
    jar.clear()
sign_in(os.environ["OWN"])
names = [p["name"] for p in json.loads(call("/api/projects"))]
assert names.count("Chantier inventé") == 1, names
assert call(open(f"{MEMORY}/address").read()) == open(f"{MEMORY}/photo", "rb").read(), "the photo is different"
print("    signed in with the new password; the chantier and the photo are there")

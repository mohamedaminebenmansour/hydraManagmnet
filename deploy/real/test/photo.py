"""TEST ONLY. Signs in through the front door like a browser, then puts or opens a photo and a voice (T186).

  python3 photo.py put <photo> <voice> <file for their addresses>     python3 photo.py get <photo> <voice> <file with their addresses>
"""
import http.cookiejar
import json
import os
import re
import sys
import urllib.request
import uuid

URL = os.environ["HYDRA_URL"]
# The sign-in cookie is « HTTPS only »; browsers accept it on localhost, Python has to be told.
policy = http.cookiejar.DefaultCookiePolicy(secure_protocols=("http", "https"))
jar = http.cookiejar.CookieJar(policy)
browser = urllib.request.build_opener(urllib.request.ProxyHandler({}), urllib.request.HTTPCookieProcessor(jar))


def call(path, body=None, kind="application/json"):
    token = next((c.value for c in jar if c.name == "XSRF-TOKEN"), "")
    headers = {"X-XSRF-TOKEN": token, "Origin": URL, **({"Content-Type": kind} if body is not None else {})}
    with browser.open(urllib.request.Request(URL + path, data=body, headers=headers), timeout=60) as answer:
        return answer.read()


mode, photo, voice, address = sys.argv[1:]
page = call("/projects").decode()  # an address of the application opens the application
assert "<app-root" in page, "the application is not served"
script = re.search(r'src="([^"]+\.js)"', page)
assert script and len(call("/" + script.group(1))) > 1000, "the program of the page is not served"

call("/api/auth/password-policy")  # gives the first cookie
call("/api/auth/login", json.dumps({"email": "gerant.demo@demo.hydra.tn", "password": os.environ["HYDRA_DEMO_PASSWORD"]}).encode())
content, sound = open(photo, "rb").read(), open(voice, "rb").read()

if mode == "put":
    projects = json.loads(call("/api/projects"))
    project = (projects if isinstance(projects, list) else projects["content"])[0]["id"]
    folders = json.loads(call(f"/api/projects/{project}/folders"))
    folder = next(f["id"] for f in (folders if isinstance(folders, list) else folders["content"]))
    b = uuid.uuid4().hex
    fields = "".join(f'--{b}\r\nContent-Disposition: form-data; name="{k}"\r\n\r\n{v}\r\n'
                     for k, v in {"title": "Photo inventee", "docType": "PHOTO"}.items())
    body = (fields + f'--{b}\r\nContent-Disposition: form-data; name="file"; filename="photo-inventee.png"\r\n'
            "Content-Type: image/png\r\n\r\n").encode() + content + f"\r\n--{b}--\r\n".encode()
    document = json.loads(call(f"/api/projects/{project}/folders/{folder}/documents/upload", body, f"multipart/form-data; boundary={b}"))
    revision = json.loads(call(f"/api/documents/{document['id']}/revisions"))[0]["id"]
    with open(address, "w") as f:
        f.write(f"/api/documents/{document['id']}/revisions/{revision}/download\n")
        message = {"id": str(uuid.uuid4()), "projectId": json.loads(call("/api/voices/start"))["sites"][0]["id"], "source": "WHATSAPP", "senderName": "Personne inventee"}
        body = (f'--{b}\r\nContent-Disposition: form-data; name="message"\r\nContent-Type: application/json\r\n\r\n{json.dumps(message)}\r\n'
                f'--{b}\r\nContent-Disposition: form-data; name="files"; filename="voix.opus"\r\nContent-Type: audio/ogg\r\n\r\n').encode() + sound + f"\r\n--{b}--\r\n".encode()
        call("/api/voices", body, f"multipart/form-data; boundary={b}")
        f.write(f"/api/voices/{message['id']}/parts/{json.loads(call('/api/voices/' + message['id']))['parts'][0]['id']}\n")
of_photo, of_voice = open(address).read().split()
assert call(of_photo) == content, "the photo is different"
assert call(of_voice) == sound, "the voice is different"
print("    photo and voice opened by their address, same content")

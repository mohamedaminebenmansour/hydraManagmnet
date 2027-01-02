# HYDRA on your PC (T441)

For a trial by the owner, with the company of the test (`docs/DEMO.md`, `docs/product/TRY-BY-HAND.md`). **Invented data only**: nothing is saved anywhere else. The real server is `docs/REAL-SERVER.md`.

## For the owner
Needed: Windows 10 or 11, 8 GB of memory, 5 GB free, Docker Desktop. No Java, no Node, nothing is built on the PC.

1. Install Docker Desktop (docker.com/products/docker-desktop), open it once.
2. Download the zip: GitHub, « Actions », « PC », the last green run of `main`, « Artifacts », `hydra-pc`. Right-click, « Extract All ».
3. Double-click `DEMARRER`. Windows may say « Windows protected your PC »: « More info », « Run anyway ».
4. Write the password on paper. It is shown once. The browser opens HYDRA.
5. `ARRETER` stops and keeps everything. `DEMARRER` comes back. `NOUVEL-ESSAI` makes a new company with a new password; the old one is closed, nothing is deleted.

| You read | It means |
|---|---|
| « Docker Desktop is not on this computer » | Step 1 |
| « Docker Desktop is closed » | HYDRA tried to open it. Open it by hand, wait for « Engine running » |
| « Port 8090 is taken… HYDRA takes 8091 » | Nothing to do: use the address that is shown |
| « HYDRA did not start » | `ARRETER`, then `DEMARRER`; then send the file that is named |

A newer zip: extract it in another folder, `ARRETER`, then `DEMARRER` of the new one. The data stays. Never go back to an older zip after that.

## How it is made
- `deploy/pc/build.sh`: three images already built (database, server, pages) in one file inside the zip. Nothing of the PC is mounted, nothing is downloaded at the start.
- `deploy/pc/files/hydra.ps1`: the three buttons. The passwords of the database are made on the PC, in `%LOCALAPPDATA%\HYDRA\hydra.env`. The password of the three people is in no file, and no longer in Docker after the next start.
- The only door is `127.0.0.1`: another machine of the network cannot open it. The server uses the limited user of the database, as the real one.

## What is proved, and what is not
GitHub (`.github/workflows/pc.yml`, `deploy/pc/test/try.ps1`) presses the three real `.bat` files on a clean Windows with its own PowerShell 5.1, in a folder with a space: Docker closed, port taken, first start, sign-in, wrong password, no other door, stop, start again, new trial, key file lost.
**Not proved there**: Docker Desktop itself (its installer, its window, its licence question, its automatic opening): GitHub does not allow it, a Docker of Linux inside WSL2 takes its place. The blue « Windows protected your PC » page, an antivirus, a company PC that forbids PowerShell, Windows 10, and a PC with 8 GB in real use were not tried either.

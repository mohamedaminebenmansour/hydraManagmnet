# 6. Comparison with other tools

Read on 28/12/2026 in the public help pages only; no account was opened. Each line gives its page. « Not seen » means that the page did not say it, not that the tool cannot do it. No picture was copied. The approval tool is Microsoft Power Automate Approvals.

## A. What each one does

| Tool | What its page says | Page |
|---|---|---|
| **Procore**, punch list | Each item has a manager, one or more assignees, and a **final approver who closes it**. With no choice, the maker takes these roles. A « Private » box. Fields for cost impact and cost code. Overdue items: an e-mail each day, which stops after 45 days | [Create a punch list item](https://support.procore.com/products/online/user-guide/project-level/punch-list/tutorials/create-a-punch-list-item) |
| **Procore**, workflows | For papers with money (commitments, change orders, invoices, direct costs) and for correspondence. People come from the **project role**. Each step has « days to complete », then reminders. Return and change while running: not seen on this page | [Workflows guide](https://support.procore.com/products/online/user-guide/company-level/workflows/tutorials/user-guide) |
| **Autodesk Build**, issues | An issue can name photos, sheets, RFIs, forms, assets, change orders, other issues. **The link works both ways** | [Issue references](https://help.autodesk.com/cloudhelp/ENU/Build-Issues/files/Issues_References_Attachments.html) |
| **Autodesk Build**, RFI | « **Ball in court** » always says who must act. Up to 10 reviewers; required ones hold the work, optional ones do not. An activity log in order of time | [Process an RFI](https://help.autodesk.com/cloudhelp/ENU/Build-Rfis/files/work-rfis/Process_RFI.html) |
| **Fieldwire**, tasks | One assignee; the maker, who comments and who is named become « watchers » | [Watchers](https://help.fieldwire.com/hc/en-us/articles/360029430291-Introduction-to-Task-Watchers) |
| **Fieldwire**, notices | Four events only: message, completed or verified, assignee changed, due date. Small changes say nothing. Each person chooses at once, daily (5 AM) or never | [Notifications](https://help.fieldwire.com/hc/en-us/articles/360005029011-Introduction-to-Notifications) |
| **PlanRadar**, approvals | An approval is put **on** a ticket: up to 20 steps, one after the other. The ticket is **locked** while it runs. One refusal ends it; correct, then start again. Reminder 3 days before, the day, and when late; who asked is told at each answer | [Approvals](https://help.planradar.com/en/approvals/) |
| **PlanRadar**, change order | A ticket form with cost impact and days, then the approval | [Change order example](https://help.planradar.com/en/change-order-example-overview/) |
| **Odoo**, Approvals | A separate app with nine kinds (contract, payment, purchase, « general »…), fields by kind, required approvers. Notices: not seen | [Approvals](https://www.odoo.com/documentation/20.0/applications/hr/approvals.html) |
| **ERPNext**, workflow | The approval is **on the paper itself**, with states for each role. One list « Workflow Actions ». If switched on, an **e-mail from which one can approve or refuse** | [Workflows](https://docs.frappe.io/erpnext/workflows) · [Workflow actions](https://docs.frappe.io/erpnext/workflow-actions) |
| **ERPNext**, versions | Who, when, which fields changed, for each paper; to be switched on for each kind of paper | [Document versioning](https://docs.frappe.io/erpnext/document-versioning) |
| **Power Automate** | Everyone, first answer, or in order. The approver can **give his request to another**; who asked can only cancel. Answer from Outlook or Teams. Time limits: not seen | [Scenarios](https://learn.microsoft.com/en-us/power-automate/approvals-howto) · [Kinds](https://learn.microsoft.com/en-us/power-automate/get-started-approvals) |

## B. Copy, adapt, do not copy

| Point | From | Decision | Why |
|---|---|---|---|
| Two-way link problem ↔ paper | Autodesk | **Copy** | The biggest hole of HYDRA (K7) |
| « Who has it » in one line on every object | Autodesk | **Copy** | HYDRA has it on requests and in « Qui bloque quoi »; not on the phone list of tickets (K8) nor well on orders (P4) |
| Four events, no more | Fieldwire | **Copy** | « C'est à vous », « réponse », « vérifié », « en retard » |
| Tell who asked at each answer | PlanRadar | **Copy** | N2 |
| Reminder before and when late | PlanRadar, Procore | **Adapt** | HYDRA knows the late steps already; one notice on the day, not each day for 45 days |
| Give my step to another person | Power Automate | **Adapt** | For an absence (P7), with the rights checked, and written in the history |
| Project role chooses the person | Procore | **Already there** | And HYDRA says « Passé : personne n'a le rôle » |
| The final approver closes | Procore | **Adapt** | HYDRA does it for the réserve; for a simple problem it slows the site |
| Cost impact on the problem | Procore, PlanRadar | **Do not copy** | An amount typed by hand would be a second truth. Show the amount of the linked order |
| Approval put on a ticket | PlanRadar | **Do not copy** | It mixes the two ideas; « Visa de document » shows the result |
| Lock the ticket during the yes | PlanRadar | **Do not copy** for tickets | The leak does not wait. For papers HYDRA locks already |
| Separate Approvals app | Odoo | **Do not copy** | A second place to look, and the paper is elsewhere |
| Approve inside the e-mail | ERPNext, Power Automate | **Do not copy now** | HYDRA e-mails have no amount and no name, on purpose. A link that opens the right page is enough (N6) |
| Up to 20 steps, 10 reviewers | PlanRadar, Autodesk | **Do not copy** | Companies of 5 to 100 people: three levels are enough |
| Versions to switch on by kind | ERPNext | **Do not copy** | HYDRA is better: always on, written by the database |

## C. Where HYDRA is already better, from what we saw
- The same engine for payment, order and site request, with a trial before the rule is saved. Not seen in the pages above.
- « Qui bloque quoi »: one page with all that waits and why. ERPNext has a list of actions; the *reason* was not seen.
- A voice becomes a problem or a request, with its author told in seconds. Not seen in the pages above.

## D. Not checked
Prices, the applications themselves, Arabic, and what these tools do in Tunisia. ERPNext pages were long and cut: rights to approve one's own paper were not seen.

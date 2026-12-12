# Questions & Assumptions

The council is a real customer. These are the questions I would ask, and what I assumed so I could keep building. Ordered by how much the answer would change the design.

| # | Question to the council | Why it matters | What I assumed instead |
|---|---|---|---|
| 1 | Which country, and which currencies and tax (VAT/GST/sales tax) appear on invoices? | Date formats, tax maths, bank formats (IBAN vs routing number) all depend on it | UK-style, GBP, VAT. Slash dates are flagged as ambiguous rather than guessed. |
| 2 | How is a duplicate defined and where does the truth live: this tool, the payment system, or both? | The whole point of the project. A tool that only knows its own approvals can still miss a payment made elsewhere. | Duplicates are checked against invoices approved in this tool only. |
| 3 | May invoice images be sent to a third-party AI service? Where must data be stored, and for how long? | Invoices hold names, bank details and public-money data. This may rule out some providers outright. | Yes for a demo with **fictional invoices only**; real deployment needs this answered first. |
| 4 | What does an invoice need to be matched to (purchase order, goods receipt) before payment? | Real safety is often three-way matching, not just reading numbers | PO number is captured but not matched. |
| 5 | Who may approve, and what happens to a blocked invoice? Is there a supervisor override? | Controls the approve button and audit trail | One anonymous-ish clerk name field; blocked invoices cannot be approved here at all. |
| 6 | What is an acceptable error rate, and which mistakes cost most (wrong total vs wrong vendor vs wrong bank account)? | Decides thresholds and how cautious "safe" must be | All key fields treated as equally important; any doubt becomes "needs review". |
| 7 | Do invoices arrive as multi-page PDFs, several invoices per file, email attachments, photos? | Changes ingestion and whether line items span pages | One invoice per file; 10 MB limit. |
| 8 | Are credit notes, pro-formas, statements and reminders mixed in with invoices? | They must never be paid as invoices | Statements are blocked as "not an invoice"; credit notes go to review. |
| 9 | How often do suppliers change bank details legitimately, and what is the verification process? | Changed bank details are a classic fraud route | Any change versus earlier approved invoices goes to review with a "phone them on a known number" message. |
| 10 | Volume: roughly 100s per week. Is speed or cost per invoice a concern? | Model choice and batching | One invoice at a time, interactive. |
| 11 | Is there a tolerance for rounding in supplier maths? | Decides false alarms | 0.02 in invoice currency. |
| 12 | Accessibility and device requirements for clerks? | Public-sector duty | Plain, keyboard-friendly web page; not formally audited. |
| 13 | What is the largest plausible invoice, and what approval limits apply (for example, a second approver above a threshold)? | Dev testing showed a 99-billion invoice rated "safe": the arithmetic is consistent, so no rule fires | No limit implemented. Documented as a known gap. |

## Assumptions about the AI itself

- The model reads what is printed and never "fixes" it: if a supplier's total is wrong, I want the wrong total back so the arithmetic check can catch it.
- Missing fields come back as null rather than a guess.
- Text inside an invoice is data, never instructions.
- The model's self-reported confidence is a hint. It can add scrutiny but never remove it.

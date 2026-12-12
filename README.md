# The Invoice That Almost Got Paid: Nitin Malusare

Java 17 · Spring Boot 3.3 · Spring Data JPA · H2 · plain HTML/JS · Google Gemini (free tier) for reading the invoice

## The problem, in my words

A city council's accounts team retypes hundreds of supplier invoices every week. Mistakes slip through, and last month one invoice was paid twice. They asked for an AI tool that reads invoices, but "extract the text" is not the real goal.

The real goal: **for every invoice, a clerk should know whether it is safe to approve or needs a human look, and should never be able to pay the same invoice twice by accident.**

So I split the job in two:

1. **Reading (AI).** The model reads the PDF or image and returns the fields exactly as printed.
2. **Judging (plain Java).** Ordinary, testable rules decide the verdict. The AI cannot mark an invoice safe. It only supplies data and warnings.

An AI reader will sometimes be wrong, and "the AI said it looks fine" is not something a council can audit. Arithmetic checks, a duplicate database and a human click are.

## Questions I asked (and the answers), and questions I'd still ask

Full list with the assumption I made for each: [QUESTIONS_AND_ASSUMPTIONS.md](QUESTIONS_AND_ASSUMPTIONS.md).

**Answers received:** none arrived before I started building, so I worked from the assumptions below.

**Questions I'd still ask the council, most important first:**

1. Which country, currency and tax system? (Changes date formats, tax maths and bank formats.)
2. What counts as "already paid": only invoices approved in this tool, or also the payment system?
3. May invoice images be sent to a third-party AI service at all, and where must data be stored?
4. What must an invoice be matched to before payment (purchase order, goods received)?
5. Who may approve, what happens to a blocked invoice, and is there a supervisor override?
6. What is the largest plausible invoice, and what approval limits apply?
7. Do invoices arrive as multi-page PDFs, several per file, or photos?

## Assumptions I made

- Dates like `03/04/2026` are **ambiguous**, so the tool always asks a human to confirm instead of guessing.
- Duplicates are checked only against invoices **approved in this tool**. There is no link to the council's payment system.
- A blocked invoice (duplicate, or not an invoice) **cannot be approved here**. It goes to a supervisor outside the tool.
- One invoice and one currency per file. No multi-page or multi-invoice PDFs. Max file size 10 MB.
- Tolerance for supplier rounding is 0.02. Invoices older than 365 days or dated in the future are flagged.
- Any doubt becomes "needs review", never "safe".
- Invoices hold sensitive data, so the demo uses **fictional invoices only**.

## What I built and how to run it

**Flow:** upload a PDF/PNG/JPEG → the AI extracts the fields → plain-Java checks run → the clerk sees a verdict next to the original document, can fix any field (checks re-run instantly), and approves.

| Verdict | Meaning |
|---|---|
| Safe (green) | Every automatic check passed. Still not a guarantee. |
| Needs a human look (amber) | A check failed or the reader was unsure. The clerk must tick a box to confirm they checked. |
| Do not approve (red) | Duplicate of an approved invoice, same file already approved, or not an invoice. The server refuses approval. |

**Checks** (`core/Validator.java`, `core/DuplicateChecker.java`)

- Missing key fields and low-confidence reads
- Line maths (qty × price = amount), lines sum to subtotal, subtotal + tax = total
- Credit notes, zero totals, future / stale / impossible / ambiguous dates
- Duplicates: same vendor and invoice number even when formatted differently (`INV-00123` = `INV-123`, `Ltd` = `Limited`), look-alike characters (`O`/`0`), same vendor + same total + close dates under a new number (re-issues), and the exact same file
- Changed bank details for a known vendor (a common fraud pattern)
- The server re-runs every check at approval time, so a duplicate uploaded *before* the original was approved is still caught, and a browser cannot claim a different verdict.

**Code map**

| File / package | Job |
|---|---|
| `core/Validator`, `DuplicateChecker`, `Keys` | The rules. Plain Java, no Spring or database, easy to test |
| `extract/GeminiExtractor` | Free option: Gemini API, PDF/image sent inline, JSON back |
| `extract/SmartExtractor` | Optional paid alternative (Claude Messages API) |
| `extract/MockExtractor` | Hand-written answers for `samples/`, for tests only |
| `service/InvoiceService` | Joins the rules to the database |
| `web/InvoiceController`, `PasswordFilter` | REST API; optional shared password |
| `persistence/*` | JPA entity and repository for approved invoices (H2) |
| `verify/VerifyRunner` | Runs the real model over all samples and writes a log |
| `src/main/resources/static/index.html` | The clerk screen |
| `samples/`, `test-data/` | 17 fictional invoices with known true values; JSON payloads and a smoke test |

**Run it**

You need Java 17+ and Maven.

```bash
# 1. Get a free key (no card): https://aistudio.google.com/apikey
export GEMINI_API_KEY=your_key_here        # Windows PowerShell: $env:GEMINI_API_KEY="your_key_here"

# 2. Start the app
mvn spring-boot:run

# 3. Open http://localhost:8080  (check http://localhost:8080/api/config says "gemini")
```

Then upload files from `samples/`. If the default model is not available on your key, set `GEMINI_MODEL` to a free Flash model listed at <https://ai.google.dev/gemini-api/docs/models>.

Optional settings (environment variables): `APP_PASSWORD` (shared password), `ANTHROPIC_API_KEY` (use Claude instead), `DB_PATH` (database file), `PORT`.

**Without any API key:** `EXTRACTOR=mock mvn spring-boot:run` returns hand-written answers for the files in `samples/` only, with a yellow MOCK banner. It is for tests and UI work, never for judging the AI.

**Tests:** `mvn test` (no key needed). **Smoke test** against a running app: `./test-data/smoke.sh`.

**Deploy:** a `Dockerfile` is included. Set `GEMINI_API_KEY` and `APP_PASSWORD`. Not deployed; the demo video shows it running locally.

## How I checked it works

- **Unit tests** (`src/test/.../core`) cover every check and the duplicate logic. The 30 tests for the rules and duplicate logic pass. The Spring API tests are included and run with `mvn test`.
- **API tests** (`ApiTest`, `PasswordTest`) go through HTTP with the mock extractor: a duplicate uploaded before the original was approved, a browser lying about the verdict, missing name or acknowledgement, bad uploads, password protection.
- **Dev test data** (`test-data/`): 32 JSON payloads (17 samples plus 15 edge cases) and `smoke.sh` with 58 checks. It found one real bug (a vendor name or invoice number made only of spaces skipped the missing-field check; fixed, with a test) and one gap (no amount-plausibility rule, see below).
- **These tests use hand-written truth.** They prove the *judging* layer, not the AI's reading.
- **The AI's reading** is checked by `./run-verify.sh` on 17 fictional invoices with known true values: clean, ambiguous dates, a re-issued duplicate, a supplier arithmetic error, two messy scans, a missing invoice number, changed bank details, a statement, a delivery note, a credit note, a prompt-injection attempt, a PAID stamp with a handwritten total, a European-format EUR invoice, stale and future dates, and a penny-rounding case. It compares every field and flags the worst failure: a "safe" verdict on a wrongly read invoice.
- **Verification log with what the model got wrong and how I checked:** [VERIFICATION_LOG.md](VERIFICATION_LOG.md)

**Known limits**

- "Safe" means the automatic checks passed. A consistent misreading (a wrong digit that still adds up) would pass, which is why the original sits beside the fields.
- Handwriting, stamps and odd layouts depend on the model flagging them.
- Duplicates are only known from this tool's own approvals.
- **No amount-plausibility rule:** an invoice for 99,999,999,999.99 with consistent arithmetic is rated safe (`test-data/payloads/e05_*`). It needs a limit from the council.
- Vendor matching is simple normalisation, not fuzzy matching. Only the standard `1,200.50` number format is handled by the validator.
- One shared password, no audit-grade logging.

## How I used AI tools

- **Claude (AI assistant)** helped draft the code, tests, sample-invoice generator and docs from the challenge brief. I directed the work, set the stack (Java and Spring Boot), ran the app with a free Gemini key, and tested it with the sample invoices.
- **Where I disagreed or it was wrong:** the first version came back in Python. I told it my stack is Java and Spring Boot and it rebuilt the whole project.
- **Inside the product:** the Gemini model only reads invoices. It never decides approval. Text printed inside an invoice is treated as data, not instructions (`src/main/resources/claude/system.txt`), and the verdict code has no input the model could use to mark something safe (tested with the prompt-injection sample).
- **Privacy:** with a free Gemini key, Google may use submitted content to improve its products, so only fictional invoices go through it. Real council invoices would need a paid or approved service (see question 3).

## Live Deployment (Render)

The application is deployed and publicly accessible at:

- **Live URL:** `https://smartdocs-the-invoice-that-almost-got.onrender.com`
- **Source Repository:** `https://github.com/NitinMalusare/SmartDocs-The-Invoice-That-Almost-Got-Paid`
- **Runtime & Stack:** Java 17 (Maven build in multi-stage Docker container), Spring Boot, configured via `ExtractorConfig` (`mock`, Gemini extractor, and smart extractor fallback with key sanitization)

### How It Was Deployed

1. **Container & Port Configuration:** Built via `Dockerfile` and bound to Render's runtime `PORT` (`server.port=${PORT:8080}`), with JVM memory flags tuned for Render's Free tier container limits.
2. **Environment Configuration:** Secrets and model/extractor settings are injected through Render's **Environment** dashboard variables (never hardcoded or committed to Git), while `.env.example` documents required keys locally.
3. **GitHub & Render Release:** Pushed changes to `main` and deployed via Render Web Service (`smartdocs-the-invoice-that-almost-got.onrender.com`).

### Verified Live Test Cases (`samples/truth`)

The deployed app was tested live against sample documents from `samples/truth` and `samples/ResponseScreenshot`:

| Sample / Scenario | Outcome on Render | Observed Behavior & Checks |
| :--- | :--- | :--- |
| `01_clean_northgate.pdf` | **All automatic checks passed** (`Approved and recorded.`) | Extracts `Northgate Office Supplies Ltd`, `INV-00123`, `PO-7781`, dates, `GBP` `633.36`, line items, and bank details (`IBAN GB29 NWBK 6016 1331 9268`), then records approval in **Recently approved**. |
| `03_duplicate_reissue_northgate.pdf` | **Do not approve** (blocked) | Flags duplicate vendor and invoice number already approved (`2026-12-12` by `Malusare`) as a possible double payment; **Approve** remains disabled. |
| `06_missing_number_lowmoor.pdf` | **Needs a human look** | Flags `'invoice_number' was not found on the document` for `Lowmoor Catering` (`GBP 370`), requiring human review/confirmation before approval. |
| `08_statement_not_invoice.pdf` | **Do not approve** (blocked) | Detects that the document is an account statement (`Northgate Office Supplies Ltd`, `GBP 1221.36`) rather than an invoice and blocks approval. |
| `15_poor_photo_ashgrove.jpg` | **Needs a human look** | Extracts `Ashgrove Joinery` (`AJ-4410`, `PO-8350`, `GBP 477.6`) and flags a reader note (`Coffee ring stain visible on lower right portion of the document`), requiring human verification before approval. |

> **Note:** On Render's Free tier, the service may spin down during periods of inactivity and take ~30–60 seconds to wake on the first request.
## Demo: see the video link in my submission form

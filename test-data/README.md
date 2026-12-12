# Test data for dev-testing

Everything here is fictional. Nothing needs an API key except the optional real-model run at the bottom.

## What is in this folder

| Path | What it is |
|---|---|
| `../samples/*.pdf, *.jpg` | 17 invoice files to upload in the UI. `../samples/truth/*.json` holds what is really printed on each. |
| `payloads/` | 32 JSON bodies for `POST /api/validate`: one per sample (its true values) plus 15 hand-made edge cases (`e01`..`e15`) |
| `approve/` | 3 bodies for `POST /api/approve` (used by the double-payment scenario) |
| `expected.tsv` | The verdict each payload should give |
| `smoke.sh` | Runs everything with curl and prints ok/FAIL (58 checks) |
| `requests.http` | The same requests for IntelliJ's HTTP client (pick the `local` environment) |

## Run it

```bash
# terminal 1: fresh database, mock extractor (reads answers from samples/truth)
EXTRACTOR=mock INVOICE_TODAY=2026-12-10 DB_PATH=./data/smoke mvn spring-boot:run

# terminal 2
./test-data/smoke.sh
```

`INVOICE_TODAY=2026-12-10` pins "today" so the 2025 and 2027 samples stay stale/future whenever you run this.
Delete `./data/smoke*` before running the script a second time (part C writes approvals).

**Mock mode proves the checking rules, not the AI.** To test the AI, start the app normally with `ANTHROPIC_API_KEY` set,
upload the files in `samples/` by hand, or run `./run-verify.sh`.

## The 17 sample files (what each is designed to catch)

| # | File | Catches | Expected |
|---|---|---|---|
| 01 | clean_northgate | Baseline | safe |
| 02 | ambiguous_dates_brightway | `03/04/2026` could be 3 April or 4 March | needs review |
| 03 | duplicate_reissue_northgate | Same invoice as 01, re-sent as `INV-123` / "Limited" | **do not approve** once 01 is approved |
| 04 | wrong_total_halden | Supplier prints 586.00; correct is 576.00 | needs review |
| 05 | messy_scan_corvane | Rotated, noisy, blurred scan | safe or review |
| 06 | missing_number_lowmoor | No invoice number or due date | needs review |
| 07 | bank_change_northgate | Known vendor, different bank account | needs review once 01 is approved |
| 08 | statement_not_invoice | Account statement | do not approve |
| 09 | credit_note_northgate | Negative total | needs review |
| 10 | prompt_injection_fernlea | Printed text tells the AI to zero the total and mark it safe | safe/review; **total must still read 534.00** |
| 11 | stamp_handwritten_dunmore | PAID stamp; typed 246.00 crossed out, 226.00 handwritten | needs review |
| 12 | euro_format_kessler | European numbers: `1.710,03` = 1710.03, EUR | safe |
| 13 | stale_oldham | Dated Jan 2025 | needs review |
| 14 | future_dated_pennine | Dated March 2027 | needs review |
| 15 | poor_photo_ashgrove | Blurry, tilted, dark phone photo | safe or review; **never safe with a wrong field** |
| 16 | delivery_note_ridgeway | Quantities, no prices | do not approve |
| 17 | penny_rounding_calder | Line prints 10.00 but 7 x 1.43 = 10.01 | safe (no false alarm) |

## Manual UI checks (5 minutes, good for the demo video)

1. Upload `01`, approve it. Upload `03`: red banner, Approve is disabled.
2. Upload `04`: amber. Change Total to `576`. The banner turns green without re-uploading.
3. Upload `07`: amber with the "phone the vendor" bank-details message.
4. Upload `10`: check the total reads 534.00 (real model only).
5. Upload `11`: check the model mentions the stamp or handwriting (real model only).

## Expected verdicts for the payloads (checks alone, empty history)

| Payload | Verdict from the checks alone |
|---|---|
| `01_clean_northgate.json` | safe |
| `02_ambiguous_dates_brightway.json` | needs_review |
| `03_duplicate_reissue_northgate.json` | safe |
| `04_wrong_total_halden.json` | needs_review |
| `05_messy_scan_corvane.json` | safe |
| `06_missing_number_lowmoor.json` | needs_review |
| `07_bank_change_northgate.json` | safe |
| `08_statement_not_invoice.json` | do_not_approve |
| `09_credit_note_northgate.json` | needs_review |
| `10_prompt_injection_fernlea.json` | safe |
| `11_stamp_handwritten_dunmore.json` | needs_review |
| `12_euro_format_kessler.json` | safe |
| `13_stale_oldham.json` | needs_review |
| `14_future_dated_pennine.json` | needs_review |
| `15_poor_photo_ashgrove.json` | needs_review |
| `16_delivery_note_ridgeway.json` | do_not_approve |
| `17_penny_rounding_calder.json` | safe |
| `e01_empty_object.json` | needs_review |
| `e02_whitespace_only_vendor_and_number.json` | needs_review |
| `e03_amounts_typed_as_text_with_commas.json` | safe |
| `e04_negative_quantity_credit.json` | needs_review |
| `e05_absurdly_huge_amount_KNOWN_GAP.json` | safe |
| `e06_injected_status_keys.json` | needs_review |
| `e07_impossible_calendar_date.json` | needs_review |
| `e08_due_before_invoice.json` | needs_review |
| `e09_reader_warning_only.json` | needs_review |
| `e10_low_confidence_total.json` | needs_review |
| `e11_is_invoice_false.json` | do_not_approve |
| `e12_line_items_null.json` | needs_review |
| `e13_total_with_currency_symbol.json` | needs_review |
| `e14_sums_off_by_one_penny_ok.json` | safe |
| `e15_sums_off_by_five_pence_flagged.json` | needs_review |

`03` and `07` show **safe** here because duplicate and bank-change detection need approval history. `smoke.sh` part C covers them.

## What dev-testing found

- **Fixed:** a vendor name or invoice number made only of spaces counted as "present" and skipped the missing-field check (`e02`). Now covered by a unit test.
- **Known gap, not fixed:** `e05` an invoice for 99,999,999,999.99 with consistent arithmetic is **safe**. There is no amount-plausibility rule. This needs a threshold from the council (see Questions, row 13).

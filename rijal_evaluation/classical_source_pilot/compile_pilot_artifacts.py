import json
from pathlib import Path

BASE_DIR = Path("rijal_evaluation/classical_source_pilot")


def main():
    pilot = json.loads((BASE_DIR / "pilot_100_results.json").read_text(encoding="utf-8"))
    trans = json.loads((BASE_DIR / "transcription_audit.json").read_text(encoding="utf-8"))

    licensing = {
        "audit_date": "2026-12-30",
        "overall_clearance_status": "NOT CLEARED for automated bundling/redistribution",
        "editions": [
            {
                "edition_id": "tahdhib_hyderabad_1907_1909",
                "work": "Tahdhib al-Tahdhib",
                "publisher_and_date": "Da'irat al-Ma'arif al-Nizamiyyah, Hyderabad, 1325-1327 AH (1907-1909 CE), 12 vols",
                "archive_org_ids": ["AAlexandrina-144997", "AAlexandrina-144998", "AAlexandrina-144999", "AAlexandrina-145000", "AAlexandrina-145001", "AAlexandrina-145002"],
                "author_copyright_status": "PUBLIC DOMAIN (Ibn Hajar d. 852 AH / 1449 CE)",
                "editor_contributions_status": "PUBLIC DOMAIN (1907-1909 collation notes; pre-1929)",
                "publisher_rights_status": "EXPIRED / PUBLIC DOMAIN (published 1907-1909, >115 years old)",
                "scan_license": "NOT CLEARED (Archive.org licenseurl=null, rights=null; Bibliotheca Alexandrina DAR terms restrict redistribution/copying without written permission via libinfo@bibalex.org)",
                "ocr_license": "NOT CLEARED (derived from BA scans on Archive.org; no explicit CC0/PD grant)",
                "text_redistribution": "Classical text itself is PD, but BA OCR derivative text is NOT CLEARED without BA permission or fresh non-restricted digitization",
                "android_app_inclusion": "NOT CLEARED as-is from AAlexandrina scans/OCR; external linking to Archive.org page URLs is permitted under BA terms",
                "commercial_permission": "NOT CLEARED",
                "verdict": "NOT CLEARED",
            },
            {
                "edition_id": "mizan_cairo_1325_saadah",
                "work": "Mizan al-Itidal",
                "publisher_and_date": "Matba'at al-Sa'adah, Cairo, 1325 AH (1907-1908 CE), Vols 2-3 only in IA",
                "archive_org_ids": ["AAlexandrina-104289", "AAlexandrina-161482"],
                "author_copyright_status": "PUBLIC DOMAIN (al-Dhahabi d. 748 AH / 1348 CE)",
                "editor_contributions_status": "PUBLIC DOMAIN (1907-1908 printing, >115 years old)",
                "publisher_rights_status": "EXPIRED / PUBLIC DOMAIN",
                "scan_license": "NOT CLEARED (Archive.org licenseurl=null; BA DAR non-redistribution terms)",
                "ocr_license": "NOT CLEARED",
                "text_redistribution": "NOT CLEARED via BA OCR; also incomplete coverage (Vol 1 and Vol 4 missing from IA Cairo 1325 set)",
                "android_app_inclusion": "NOT CLEARED",
                "commercial_permission": "NOT CLEARED",
                "verdict": "NOT CLEARED",
            },
            {
                "edition_id": "mizan_lucknow_1301",
                "work": "Mizan al-Itidal",
                "publisher_and_date": "Anwar Muhammadi, Lucknow, 1301 AH (1884 CE), Vol 1 lithograph",
                "archive_org_ids": ["AAlexandrina-128227"],
                "author_copyright_status": "PUBLIC DOMAIN",
                "editor_contributions_status": "PUBLIC DOMAIN (1884 CE)",
                "publisher_rights_status": "EXPIRED / PUBLIC DOMAIN",
                "scan_license": "NOT CLEARED (BA DAR terms, licenseurl=null)",
                "ocr_license": "NOT CLEARED (and OCR quality unusable: 31.3% char / 0% word accuracy)",
                "text_redistribution": "NOT CLEARED",
                "android_app_inclusion": "NOT CLEARED",
                "commercial_permission": "NOT CLEARED",
                "verdict": "NOT CLEARED",
            },
            {
                "edition_id": "taqrib_lucknow_1290_1308_1937",
                "work": "Taqrib al-Tahdhib",
                "publisher_and_date": "1290 AH (1873/74), 1308 AH (1890), and 1937 Nawalkishur Lucknow lithographs",
                "archive_org_ids": ["AAlexandrina-164742", "AAlexandrina-088456", "AAlexandrina-138043"],
                "author_copyright_status": "PUBLIC DOMAIN",
                "editor_contributions_status": "1290/1308 PD; 1937 marginalia ('Ta'qib al-Taqrib') NOT CLEARED (uncertain author death date, <95 yrs)",
                "publisher_rights_status": "1290/1308 PD; 1937 NOT CLEARED",
                "scan_license": "NOT CLEARED (BA DAR terms, licenseurl=null)",
                "ocr_license": "NOT CLEARED (and OCR unusable: 30-51% char accuracy due to lithography & marginalia)",
                "text_redistribution": "NOT CLEARED",
                "android_app_inclusion": "NOT CLEARED",
                "commercial_permission": "NOT CLEARED",
                "verdict": "NOT CLEARED",
            },
            {
                "edition_id": "taqrib_awwamah_1986",
                "work": "Taqrib al-Tahdhib (Critical Edition)",
                "publisher_and_date": "Dar al-Rashid, Aleppo, ed. Muhammad 'Awwamah (1986)",
                "archive_org_ids": ["azm101010_gmail_1531"],
                "author_copyright_status": "PUBLIC DOMAIN (Ibn Hajar's base text)",
                "editor_contributions_status": "IN COPYRIGHT (living/contemporary editor critical notes, numbering, punctuation)",
                "publisher_rights_status": "IN COPYRIGHT (Dar al-Rashid)",
                "scan_license": "NOT CLEARED (user upload, licenseurl=null)",
                "ocr_license": "UNUSABLE / NOT CLEARED (garbled CMap ASCII encoding)",
                "text_redistribution": "PROHIBITED without license",
                "android_app_inclusion": "PROHIBITED",
                "commercial_permission": "PROHIBITED",
                "verdict": "NOT CLEARED (COPYRIGHTED EDITION)",
            },
            {
                "edition_id": "mizan_bajawi_1963",
                "work": "Mizan al-Itidal (Critical Edition)",
                "publisher_and_date": "Isa al-Babi al-Halabi / Dar al-Ma'rifah, ed. 'Ali Muhammad al-Bajawi (1963; d. 1979)",
                "archive_org_ids": ["Mizan_Al_Itidal_Thahabi", "AAlexandrina-146399"],
                "author_copyright_status": "PUBLIC DOMAIN (al-Dhahabi's base text)",
                "editor_contributions_status": "IN COPYRIGHT (al-Bajawi d. 1979 -> within 50/70 pma protection term in Egypt/Lebanon/international)",
                "publisher_rights_status": "IN COPYRIGHT (Dar al-Ma'rifah / Halabi)",
                "scan_license": "NOT CLEARED (note AAlexandrina-146399 was mis-cataloged as '19--?' / 'د.ن' in IA metadata despite visually showing Dar al-Ma'rifah / al-Bajawi Vol 4)",
                "ocr_license": "NOT CLEARED",
                "text_redistribution": "PROHIBITED without license",
                "android_app_inclusion": "PROHIBITED",
                "commercial_permission": "PROHIBITED",
                "verdict": "NOT CLEARED (COPYRIGHTED EDITION)",
            },
        ],
    }
    (BASE_DIR / "licensing_audit.json").write_text(json.dumps(licensing, ensure_ascii=False, indent=2), encoding="utf-8")

    # Save verified/high-confidence sample entries from pilot_100_results.json for reference
    samples_verified = []
    for r in pilot["results"]:
        if r["classification"] in ("VERIFIED", "PROBABLE") and r["best_match"]:
            bm = r["best_match"]
            samples_verified.append({
                "pilot_index": r["pilot_index"],
                "rawi_id": r["rawi_id"],
                "name": r["name"],
                "nickname": r["nickname"],
                "classification": r["classification"],
                "edition_label": bm["edition_label"],
                "identifier": bm["identifier"],
                "leaf": bm["leaf"],
                "scan_url": bm["scan_url"],
                "signals": bm["signals"],
                "snippet": bm["snippet"][:220],
            })
    (BASE_DIR / "verified_sample_entries.json").write_text(json.dumps(samples_verified, ensure_ascii=False, indent=2), encoding="utf-8")
    print(f"Saved licensing_audit.json and verified_sample_entries.json ({len(samples_verified)} rows).")
    print("Pilot summary:", pilot["summary"]["classification_counts"])
    print("Transcription aggregates:", trans["aggregates"])


if __name__ == "__main__":
    main()

#!/usr/bin/env python3
"""
Builds the Stage 7 Human Scholarly Review Package from the preserved Stage 6
Ibn Sa'd Vol. 5 pilot (Wellcome Collection PDM 1.0, b31366272_0005).

This script is strictly read-only with respect to Stage 6 files and NEVER
promotes any entry to VERIFIED or APPROVED, nor invents reviewer identities.
"""
import hashlib
import json
import os

SRC_PATH = "rijal_evaluation/stage6_wellcome_pilot/wellcome_ibnsad_v5_pilot_entries.json"
OUT_DIR = "rijal_evaluation/stage7_human_review"

FLAGGED_TIER2_KEYS = {
    "musa_ibn_talha",
    "muhammad_ibn_sad_ibn_abi_waqqas",
    "amir_ibn_sad",
    "ata_ibn_yasar",
    "sulayman_ibn_yasar",
    "qabisa_ibn_dhuayb",
    "abu_murra",
    "urwa_ibn_al_zubayr",
}

URWA_ADDENDUM = {
    "pagesInspected": "134–135",
    "scanIdx": [436, 435],
    "localJpgPaths": [
        "rijal_evaluation/wellcome_pdm_audit/ibnsad_idx_436.jpg",
        "rijal_evaluation/wellcome_pdm_audit/ibnsad_idx_435.jpg",
    ],
    "iiifUrls": [
        "https://iiif.wellcomecollection.org/image/b31366272_0005_0437.jp2/full/1200,/0/default.jpg",
        "https://iiif.wellcomecollection.org/image/b31366272_0005_0436.jp2/full/1200,/0/default.jpg",
    ],
    "biographyComplete": True,
    "nextBiographyOnPage135": "المنذر بن الزبير",
    "deathReportArabicExcerpt": (
        "قال أخبرنا محمد بن عمر قال نا عبد الحكيم بن عبد الله بن ابى فروة قال * "
        "مات عروة بن الزبير فى امواله بمحاج فى ناحية الفرع ودفن هناك يوم الجمعة سنة اربع وتسعين ن "
        "قال محمد بن عمر * وكان يقال لهذه السنة سنة الفقهاء لكثرة من مات منهم فيها "
        "وكان عروة يكنى ابا عبد الله وله بالمدينة دار ربّة ن"
    ),
    "deathReportNote": (
        "Death year 94 AH (Friday, 'Year of the Jurists' / سنة الفقهاء) and kunya أبا عبد الله "
        "are explicitly attributed to محمد بن عمر [al-Wāqidī, d. 207 AH] via عبد الحكيم بن عبد الله بن أبي فروة. "
        "Uncertain printed orthography on p. 135 line 13: بمحاج vs. بمجاح (requires human scholar visual confirmation). "
        "Also note p. 134 line 25–26 contains al-Zuhrī's praise: 'اذا حدّثني عروة ثمّ حدّثتني عمرة يصدق عندي حديث عروة "
        "فلمّا تبحّرتها اذا عروة بحر لا يُنْزَف'. This addendum is NOT yet appended to the Stage 6 pilot record "
        "pending human scholar review."
    ),
    "humanVerificationStatus": "UNVERIFIED",
    "approvalStatus": "PENDING",
}


def sha256_utf8(text: str) -> str:
    return hashlib.sha256((text or "").encode("utf-8")).hexdigest()


def assign_tier(entry: dict) -> str:
    cat = entry.get("matchCategory")
    key = entry.get("entryKey")
    conflict = (entry.get("conflictingEvidence") or "").strip()
    if cat == "AMBIGUOUS":
        return "TIER_3_AMBIGUOUS_DO_NOT_LINK"
    if cat == "UNMATCHED":
        return "TIER_3_UNMATCHED_REFERENCE_ONLY"
    if key in FLAGGED_TIER2_KEYS or len(conflict) > 0:
        return "TIER_2_FLAGGED_FOR_CLOSE_REVIEW"
    return "TIER_1_STRONGEST_COMPLETE_CANDIDATES"


def main() -> None:
    os.makedirs(OUT_DIR, exist_ok=True)
    with open(SRC_PATH, "r", encoding="utf-8") as f:
        src = json.load(f)

    critics = src.get("critics", [])
    entries = src.get("entries", [])

    queue_items = []
    sha_mismatches = 0

    for e in entries:
        text_ar = e.get("transcribedTextArabic") or ""
        recomputed = sha256_utf8(text_ar)
        stored = e.get("sha256Utf8") or ""
        sha_ok = recomputed == stored
        if not sha_ok:
            sha_mismatches += 1

        tier = assign_tier(e)
        item = {
            "entryKey": e["entryKey"],
            "tier": tier,
            "matchCategory": e["matchCategory"],
            "proposedRawiId": e.get("rawiId"),
            "entryHeadingArabic": e.get("entryHeadingArabic"),
            "printedPage": e.get("printedPage"),
            "scanIdxStart": e.get("scanIdxStart"),
            "scanIdxEnd": e.get("scanIdxEnd"),
            "wellcomeIiifUrl": e.get("pageUrl"),
            "transcribedTextArabic": text_ar,
            "sha256Utf8": stored,
            "sha256VerifiedMatch": sha_ok,
            "kunya": e.get("kunya"),
            "nasab": e.get("nasab"),
            "deathInfo": e.get("deathInfo"),
            "independentIdentifyingEvidence": e.get("independentIdentifyingEvidence"),
            "conflictingEvidence": e.get("conflictingEvidence"),
            "evaluations": e.get("evaluations", []),
            "relationships": e.get("relationships", []),
            "notes": e.get("notes"),
            "stage6Status": {
                "transcriptionStatus": e.get("transcriptionStatus"),
                "humanVerificationStatus": e.get("humanVerificationStatus"),
                "approvalStatus": e.get("approvalStatus"),
                "reviewer": e.get("reviewer"),
            },
            "scholarDecision": {
                "decision": "PENDING_HUMAN_SCHOLAR",
                "reviewerName": None,
                "reviewerCredentials": None,
                "reviewDate": None,
                "decisionNotes": None,
            },
        }
        if e["entryKey"] == "urwa_ibn_al_zubayr":
            item["stage7ContinuationAddendum"] = URWA_ADDENDUM
        queue_items.append(item)

    tier_order = [
        "TIER_1_STRONGEST_COMPLETE_CANDIDATES",
        "TIER_2_FLAGGED_FOR_CLOSE_REVIEW",
        "TIER_3_AMBIGUOUS_DO_NOT_LINK",
        "TIER_3_UNMATCHED_REFERENCE_ONLY",
    ]
    queue_items.sort(key=lambda x: (tier_order.index(x["tier"]), x.get("printedPage") or ""))

    counts = {t: sum(1 for i in queue_items if i["tier"] == t) for t in tier_order}

    package_json = {
        "packageVersion": "stage7-human-review-v1",
        "sourceTitle": "Ibn Saʿd, Kitāb al-Ṭabaqāt al-Kabīr, Vol. 5 (Leiden: Brill, 1905, ed. K. V. Zetterstéen)",
        "sourceRightsStatus": src.get("sourceRightsStatus"),
        "sourceKey": src.get("sourceKey"),
        "secondaryClearedEditionNotExtracted": {
            "title": "Imām al-Nawawī, Tahdhīb al-Asmāʾ wa-al-Lughāt, Part 1 (Göttingen, 1842–47, ed. F. Wüstenfeld)",
            "wellcomeIiifManifest": "https://iiif.wellcomecollection.org/presentation/v2/b30092966",
            "status": "CLEARED_NOT_YET_EXTRACTED",
        },
        "verificationPolicy": (
            "NO record may be promoted to VERIFIED or APPROVED without an identified, qualified human scholar "
            "visually comparing the Wellcome IIIF page scan against the Arabic transcription, verifying the "
            "Hadith-KG rawi_id identity match, and confirming critic attribution (Ibn Saʿd d. 230 vs. al-Wāqidī d. 207)."
        ),
        "totals": {
            "totalStagedPassages": len(queue_items),
            "sha256Mismatches": sha_mismatches,
            "humanVerifiedBiographies": 0,
            "humanApprovedEvaluations": 0,
            "humanVerifiedRelationships": 0,
            "tierCounts": counts,
        },
        "criticsAwaitingReview": critics,
        "urwaCompletionAddendum": URWA_ADDENDUM,
        "reviewQueue": queue_items,
    }

    json_path = os.path.join(OUT_DIR, "review_queue.json")
    with open(json_path, "w", encoding="utf-8") as f:
        json.dump(package_json, f, ensure_ascii=False, indent=2)

    # Generate concise, readable HUMAN_REVIEW_PACKAGE.md
    lines = [
        "# Stage 7 Human Scholarly Review Package — Ibn Saʿd Vol. 5 (Leiden 1905)",
        "",
        "**Status:** ALL 29 passages remain **UNVERIFIED / PENDING HUMAN REVIEW**. Zero records have been promoted to `VERIFIED` or `APPROVED`.",
        "",
        "- **Source Edition:** Ibn Saʿd, *Kitāb al-Ṭabaqāt al-Kabīr*, Vol. 5 (Leiden: E. J. Brill, 1905, ed. K. V. Zetterstéen), Wellcome Collection `b31366272_0005` (`PDM 1.0`, `CLEARED`).",
        "- **SHA-256 Integrity Check:** %d / %d exact UTF-8 matches (`%d` mismatches)." % (len(queue_items) - sha_mismatches, len(queue_items), sha_mismatches),
        "- **Critic Attribution Gate:** Verify every `qawl` strictly distinguishes **Ibn Saʿd (d. 230 AH)** from **Muḥammad b. ʿUmar al-Wāqidī (d. 207 AH, `rawi_id=30276`)**.",
        "- **Human Verification Requirement:** For each entry, compare the Wellcome IIIF scan directly against the verbatim Arabic transcription, verify `rawi_id` identity independently, and record decision (`APPROVE` / `REJECT` / `REVISE`) with reviewer name, credentials, and date.",
        "- **Secondary Cleared Edition (Not Yet Extracted):** Imām al-Nawawī, *Tahdhīb al-Asmāʾ wa-al-Lughāt*, Part 1 (Göttingen, 1842–47, Wellcome `b30092966`, 888 canvases) remains queued with zero passages extracted.",
        "",
        "## Priority Tier Counts",
        "",
        "- **Tier 1 — Strongest Complete Candidates:** %d" % counts["TIER_1_STRONGEST_COMPLETE_CANDIDATES"],
        "- **Tier 2 — Flagged for Close Scholarly Review:** %d" % counts["TIER_2_FLAGGED_FOR_CLOSE_REVIEW"],
        "- **Tier 3A — Ambiguous (Do NOT Link):** %d" % counts["TIER_3_AMBIGUOUS_DO_NOT_LINK"],
        "- **Tier 3B — Unmatched (No Hadith-KG ID):** %d" % counts["TIER_3_UNMATCHED_REFERENCE_ONLY"],
        "",
        "## Stage 7 Continuation Addendum — عروة بن الزبير (`rawi_id = 5594`, pp. 134–135)",
        "",
        "- **Local scans fetched:** `ibnsad_idx_436.jpg` (p. 134) & `ibnsad_idx_435.jpg` (p. 135).",
        "- **Biography completes on p. 135**, followed immediately by **المنذر بن الزبير**.",
        "- **Death report excerpt (p. 135 lines 12–16):**",
        "> " + URWA_ADDENDUM["deathReportArabicExcerpt"],
        "- **Verification note:** " + URWA_ADDENDUM["deathReportNote"],
        "",
    ]

    tier_titles = {
        "TIER_1_STRONGEST_COMPLETE_CANDIDATES": "Tier 1 — Strongest Complete Candidates",
        "TIER_2_FLAGGED_FOR_CLOSE_REVIEW": "Tier 2 — Flagged for Close Scholarly Review",
        "TIER_3_AMBIGUOUS_DO_NOT_LINK": "Tier 3A — Ambiguous (Do NOT Link Without Resolution)",
        "TIER_3_UNMATCHED_REFERENCE_ONLY": "Tier 3B — Unmatched (Reference Only — No Hadith-KG ID)",
    }

    for tier in tier_order:
        lines.append("## " + tier_titles[tier])
        lines.append("")
        subset = [i for i in queue_items if i["tier"] == tier]
        for idx, item in enumerate(subset, 1):
            lines.append("### %d. %s (`%s`)" % (idx, item["entryHeadingArabic"], item["entryKey"]))
            lines.append("- **Match Category:** `%s` | **Proposed `rawi_id`:** `%s` | **Pages:** `%s`" % (
                item["matchCategory"], item["proposedRawiId"], item["printedPage"]
            ))
            lines.append("- **Wellcome IIIF Scan:** %s" % item["wellcomeIiifUrl"])
            lines.append("- **SHA-256 (UTF-8):** `%s` (verified match: `%s`)" % (
                item["sha256Utf8"], item["sha256VerifiedMatch"]
            ))
            if item.get("deathInfo"):
                lines.append("- **Death Info:** %s" % item["deathInfo"])
            if item.get("independentIdentifyingEvidence"):
                lines.append("- **Identifying Evidence:** %s" % item["independentIdentifyingEvidence"])
            if item.get("conflictingEvidence"):
                lines.append("- **⚠ Flagged Conflict / Question:** %s" % item["conflictingEvidence"])
            if item.get("evaluations"):
                lines.append("- **Evaluations (%d):**" % len(item["evaluations"]))
                for ev in item["evaluations"]:
                    lines.append("  - Critic `%s`: %s" % (
                        ev.get("criticKey"), ev.get("statementArabic") or ev.get("exactArabicStatement") or ev
                    ))
            lines.append("- **Relationships Staged:** %d" % len(item.get("relationships", [])))
            lines.append("- **Verbatim Transcribed Arabic:**")
            lines.append("> " + (item["transcribedTextArabic"] or "").replace("\n", " "))
            lines.append("- **Scholar Decision:** `[ ] APPROVE`  `[ ] REJECT`  `[ ] REVISE`  |  Reviewer: __________  Date: __________")
            lines.append("")

    md_path = os.path.join(OUT_DIR, "HUMAN_REVIEW_PACKAGE.md")
    with open(md_path, "w", encoding="utf-8") as f:
        f.write("\n".join(lines))

    print("Wrote", json_path, "and", md_path)
    print("Totals:", json.dumps(package_json["totals"], ensure_ascii=False))


if __name__ == "__main__":
    main()

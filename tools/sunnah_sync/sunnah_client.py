"""Rate-limited, capped HTTP client for the official Sunnah.com API v1.

Reads SUNNAH_API_KEY strictly from the environment. Never logs or serializes
the API key.
"""

from __future__ import annotations

import datetime as dt
import email.utils
import json
import os
import random
import time
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path
from typing import Any, Callable, Dict, List, Optional, Tuple

DEFAULT_BASE_URL = "https://api.sunnah.com/v1"
DEFAULT_MAX_RPS = 4.0  # Stay safely under the documented 5 req/s limit.
MAX_ALLOWED_RPS = 4.5
DEFAULT_DAILY_CAP = 4500  # Stay safely under the documented 5,000 req/day limit.
MAX_ALLOWED_DAILY_CAP = 4999
MAX_PAGE_LIMIT = 100


class SunnahApiError(RuntimeError):
    """Raised on unrecoverable Sunnah.com API failures."""

    def __init__(
        self,
        message: str,
        *,
        status_code: Optional[int] = None,
        request_url: Optional[str] = None,
        response_excerpt: Optional[str] = None,
    ) -> None:
        super().__init__(message)
        self.status_code = status_code
        self.request_url = request_url
        self.response_excerpt = response_excerpt


class DailyQuotaExceededError(SunnahApiError):
    """Raised when the configured daily request cap would be exceeded."""


class SunnahApiClient:
    """Thread-single, rate-limited client for https://api.sunnah.com/v1."""

    def __init__(
        self,
        api_key: Optional[str] = None,
        base_url: str = DEFAULT_BASE_URL,
        max_rps: float = DEFAULT_MAX_RPS,
        daily_cap: int = DEFAULT_DAILY_CAP,
        max_retries: int = 5,
        timeout_seconds: float = 30.0,
        usage_file: Optional[Path] = None,
        http_get: Optional[Callable[[str, Dict[str, str], float], Tuple[int, Dict[str, str], str]]] = None,
        sleep_fn: Callable[[float], None] = time.sleep,
        monotonic_fn: Callable[[], float] = time.monotonic,
        now_utc_fn: Callable[[], dt.datetime] = lambda: dt.datetime.now(dt.timezone.utc),
    ) -> None:
        resolved_key = api_key if api_key is not None else os.environ.get("SUNNAH_API_KEY", "")
        if not resolved_key.strip():
            raise ValueError(
                "SUNNAH_API_KEY environment variable is required and must be non-empty."
            )
        if max_rps <= 0 or max_rps > MAX_ALLOWED_RPS:
            raise ValueError(f"max_rps must be in (0, {MAX_ALLOWED_RPS}], got {max_rps}")
        if daily_cap <= 0 or daily_cap > MAX_ALLOWED_DAILY_CAP:
            raise ValueError(
                f"daily_cap must be in (0, {MAX_ALLOWED_DAILY_CAP}], got {daily_cap}"
            )

        normalized_base = base_url.strip().rstrip("/")
        parsed_base = urllib.parse.urlsplit(normalized_base)
        if parsed_base.scheme != "https" or not parsed_base.netloc:
            raise ValueError(f"base_url must be an https:// URL, got {base_url!r}")
        if not parsed_base.path.endswith("/v1"):
            raise ValueError(
                f"base_url must end with '/v1' per Sunnah.com API spec.v1.yml, got {base_url!r}"
            )

        self._api_key = resolved_key.strip()
        self.base_url = normalized_base
        self.min_interval = 1.0 / max_rps
        self.daily_cap = daily_cap
        self.max_retries = max_retries
        self.timeout_seconds = timeout_seconds
        self.usage_file = usage_file
        self._http_get = http_get or self._default_http_get
        self._sleep = sleep_fn
        self._monotonic = monotonic_fn
        self._now_utc = now_utc_fn

        self._last_request_at: Optional[float] = None
        self._requests_date: str = self._today_str()
        self._requests_today: int = 0
        self.total_requests_session: int = 0
        self._load_daily_usage()

    def _today_str(self) -> str:
        return self._now_utc().date().isoformat()

    def _load_daily_usage(self) -> None:
        if not self.usage_file or not self.usage_file.exists():
            return
        try:
            payload = json.loads(self.usage_file.read_text(encoding="utf-8"))
            if payload.get("date") == self._today_str():
                self._requests_date = payload["date"]
                self._requests_today = int(payload.get("count", 0))
        except Exception:
            # Corrupt usage counter resets only after warning; never blocks safe startup.
            self._requests_today = 0

    def _persist_daily_usage(self) -> None:
        if not self.usage_file:
            return
        self.usage_file.parent.mkdir(parents=True, exist_ok=True)
        tmp = self.usage_file.with_suffix(".tmp")
        tmp.write_text(
            json.dumps(
                {
                    "date": self._requests_date,
                    "count": self._requests_today,
                    "daily_cap": self.daily_cap,
                },
                indent=2,
            ),
            encoding="utf-8",
        )
        tmp.replace(self.usage_file)

    @property
    def requests_today(self) -> int:
        if self._requests_date != self._today_str():
            self._requests_date = self._today_str()
            self._requests_today = 0
        return self._requests_today

    def _redact(self, message: str) -> str:
        return message.replace(self._api_key, "[REDACTED]")

    def _default_http_get(
        self, url: str, headers: Dict[str, str], timeout: float
    ) -> Tuple[int, Dict[str, str], str]:
        req = urllib.request.Request(url, headers=headers, method="GET")
        try:
            with urllib.request.urlopen(req, timeout=timeout) as resp:
                resp_headers = {k.lower(): v for k, v in resp.headers.items()}
                body = resp.read().decode("utf-8")
                return resp.status, resp_headers, body
        except urllib.error.HTTPError as err:
            resp_headers = {k.lower(): v for k, v in err.headers.items()} if err.headers else {}
            body = err.read().decode("utf-8", errors="replace") if err.fp else ""
            return err.code, resp_headers, body

    def _enforce_rate_limit(self) -> None:
        now = self._monotonic()
        if self._last_request_at is not None:
            elapsed = now - self._last_request_at
            remaining = self.min_interval - elapsed
            if remaining > 0:
                self._sleep(remaining)
        self._last_request_at = self._monotonic()

    def _check_and_increment_quota(self) -> None:
        today = self._today_str()
        if self._requests_date != today:
            self._requests_date = today
            self._requests_today = 0
        if self._requests_today >= self.daily_cap:
            raise DailyQuotaExceededError(
                f"Daily request cap reached ({self._requests_today}/{self.daily_cap}) for {today}."
            )
        self._requests_today += 1
        self.total_requests_session += 1
        self._persist_daily_usage()

    def _parse_retry_after(self, header_value: Optional[str]) -> Optional[float]:
        if not header_value:
            return None
        value = header_value.strip()
        if not value:
            return None
        try:
            seconds = float(value)
            return max(0.0, seconds)
        except ValueError:
            pass
        try:
            parsed_dt = email.utils.parsedate_to_datetime(value)
            if parsed_dt.tzinfo is None:
                parsed_dt = parsed_dt.replace(tzinfo=dt.timezone.utc)
            delta = (parsed_dt - self._now_utc()).total_seconds()
            return max(0.0, delta)
        except Exception:
            return None

    def build_url(self, path: str, params: Optional[Dict[str, Any]] = None) -> str:
        """Builds the exact final request URL while guaranteeing the /v1 base prefix."""
        clean_path = "/" + path.lstrip("/")
        url = f"{self.base_url}{clean_path}"
        if params:
            encoded = urllib.parse.urlencode(
                {k: v for k, v in params.items() if v is not None}
            )
            if encoded:
                url = f"{url}?{encoded}"
        if not url.startswith(f"{self.base_url}/"):
            raise ValueError(f"Constructed API URL lost required base prefix {self.base_url!r}: {url!r}")
        return url

    def get_json_with_meta(
        self, path: str, params: Optional[Dict[str, Any]] = None
    ) -> Tuple[Any, Dict[str, Any]]:
        url = self.build_url(path, params=params)
        safe_url = self._redact(url)

        headers = {
            "X-API-Key": self._api_key,
            "Accept": "application/json",
            "User-Agent": "SadaqahApps-HadithLibrary-Sync/1.0",
        }

        last_error: Optional[str] = None
        for attempt in range(self.max_retries + 1):
            self._enforce_rate_limit()
            self._check_and_increment_quota()
            try:
                status, resp_headers, body = self._http_get(url, headers, self.timeout_seconds)
            except Exception as exc:
                last_error = self._redact(f"Network error on {safe_url}: {exc}")
                if attempt >= self.max_retries:
                    raise SunnahApiError(last_error, request_url=safe_url) from exc
                backoff = min(60.0, (2 ** attempt) + random.uniform(0.0, 0.25))
                self._sleep(backoff)
                continue

            content_type = next(
                (v for k, v in resp_headers.items() if k.lower() == "content-type"),
                None,
            )
            body_length = len(body.encode("utf-8"))

            if status == 200:
                try:
                    parsed = json.loads(body)
                except json.JSONDecodeError as exc:
                    raise SunnahApiError(
                        self._redact(f"Invalid JSON returned from {safe_url}: {exc}"),
                        status_code=status,
                        request_url=safe_url,
                        response_excerpt=self._redact(body[:240]),
                    ) from exc
                meta: Dict[str, Any] = {
                    "requestUrl": safe_url,
                    "httpStatus": status,
                    "contentType": content_type,
                    "bodyLength": body_length,
                    "responseExcerpt": self._redact(body[:240]),
                }
                return parsed, meta

            if status == 429 or 500 <= status < 600:
                excerpt = self._redact(body[:240])
                last_error = self._redact(f"HTTP {status} on {safe_url}")
                if attempt >= self.max_retries:
                    raise SunnahApiError(
                        f"{last_error} after {self.max_retries + 1} attempts.",
                        status_code=status,
                        request_url=safe_url,
                        response_excerpt=excerpt,
                    )
                retry_after = self._parse_retry_after(resp_headers.get("retry-after"))
                backoff = (
                    retry_after
                    if retry_after is not None
                    else min(60.0, (2 ** attempt) + random.uniform(0.0, 0.25))
                )
                self._sleep(backoff)
                continue

            excerpt = self._redact(body[:240])
            raise SunnahApiError(
                self._redact(f"HTTP {status} on {safe_url}: {excerpt}"),
                status_code=status,
                request_url=safe_url,
                response_excerpt=excerpt,
            )

        raise SunnahApiError(last_error or f"Failed request to {safe_url}", request_url=safe_url)

    def get_json(self, path: str, params: Optional[Dict[str, Any]] = None) -> Dict[str, Any]:
        parsed, _ = self.get_json_with_meta(path, params=params)
        return parsed

    def list_collections(self, limit: int = MAX_PAGE_LIMIT) -> List[Dict[str, Any]]:
        return self._fetch_all_pages("/collections", limit=limit)

    def get_collection(self, collection_name: str) -> Dict[str, Any]:
        return self.get_json(f"/collections/{urllib.parse.quote(collection_name, safe='')}")

    def list_books(self, collection_name: str, limit: int = MAX_PAGE_LIMIT) -> List[Dict[str, Any]]:
        encoded = urllib.parse.quote(collection_name, safe="")
        return self._fetch_all_pages(f"/collections/{encoded}/books", limit=limit)

    def get_book(self, collection_name: str, book_number: str) -> Dict[str, Any]:
        col = urllib.parse.quote(collection_name, safe="")
        book = urllib.parse.quote(book_number, safe="")
        return self.get_json(f"/collections/{col}/books/{book}")

    def list_chapters(
        self, collection_name: str, book_number: str, limit: int = MAX_PAGE_LIMIT
    ) -> List[Dict[str, Any]]:
        col = urllib.parse.quote(collection_name, safe="")
        book = urllib.parse.quote(book_number, safe="")
        return self._fetch_all_pages(f"/collections/{col}/books/{book}/chapters", limit=limit)

    def fetch_book_hadiths_page_with_meta(
        self, collection_name: str, book_number: str, page: int, limit: int = MAX_PAGE_LIMIT
    ) -> Tuple[Any, Dict[str, Any]]:
        col = urllib.parse.quote(collection_name, safe="")
        book = urllib.parse.quote(book_number, safe="")
        clamped_limit = max(1, min(MAX_PAGE_LIMIT, limit))
        return self.get_json_with_meta(
            f"/collections/{col}/books/{book}/hadiths",
            params={"page": page, "limit": clamped_limit},
        )

    def fetch_book_hadiths_page(
        self, collection_name: str, book_number: str, page: int, limit: int = MAX_PAGE_LIMIT
    ) -> Dict[str, Any]:
        parsed, _ = self.fetch_book_hadiths_page_with_meta(
            collection_name, book_number, page=page, limit=limit
        )
        return parsed

    def get_hadith_by_number_with_meta(
        self, collection_name: str, hadith_number: str
    ) -> Tuple[Any, Dict[str, Any]]:
        """Queries documented GET /collections/{collectionName}/hadiths/{hadithNumber} (spec.v1.yml)."""
        col = urllib.parse.quote(collection_name, safe="")
        num = urllib.parse.quote(str(hadith_number), safe="")
        return self.get_json_with_meta(f"/collections/{col}/hadiths/{num}")

    def fetch_collection_hadiths_page(
        self,
        collection_name: str,
        page: int,
        limit: int = MAX_PAGE_LIMIT,
        book_number: Optional[str] = None,
    ) -> Dict[str, Any]:
        """Queries the documented GET /hadiths endpoint (spec.v1.yml).

        Note: `/collections/{collectionName}/hadiths` does not exist in spec.v1.yml
        and returns AWS API Gateway HTTP 403 'Missing Authentication Token'.
        """
        clamped_limit = max(1, min(MAX_PAGE_LIMIT, limit))
        params: Dict[str, Any] = {
            "collection": collection_name,
            "page": page,
            "limit": clamped_limit,
        }
        if book_number is not None and str(book_number).strip():
            params["bookNumber"] = str(book_number).strip()
        return self.get_json("/hadiths", params=params)

    def _fetch_all_pages(self, path: str, limit: int = MAX_PAGE_LIMIT) -> List[Dict[str, Any]]:
        clamped_limit = max(1, min(MAX_PAGE_LIMIT, limit))
        page = 1
        items: List[Dict[str, Any]] = []
        while True:
            payload = self.get_json(path, params={"page": page, "limit": clamped_limit})
            page_items = payload.get("data", [])
            if not isinstance(page_items, list):
                raise SunnahApiError(f"Unexpected pagination payload on {path}: missing data list")
            items.extend(page_items)
            next_page = payload.get("next")
            if not next_page or not page_items:
                break
            page = int(next_page)
        return items

import logging
import re
import time
from typing import Dict, NamedTuple, Optional

from src import http_client
from src.synonym_resolver import SynonymResolver
from utils.helper import label_text

logger = logging.getLogger("fda_client.py")


# What became of a label lookup. "Unreachable" is kept apart from "no label":
# the first says nothing about the medicine, and may work in a minute.
FOUND = "found"
NO_LABEL = "no_label"
UNREACHABLE = "unreachable"

RETRY_DELAY_SECONDS = 0.5

# "4 CONTRAINDICATIONS" and "Indications and Usage:" at the top of a section.
_SECTION_TITLE = re.compile(
    r"^\s*(?:\d+(?:\.\d+)*\s+)?(?:indications?\s*(?:and|&)\s*usage|contraindications?)\b[\s:.]*",
    re.IGNORECASE,
)

# "( 4 , 5.1 )" and "[ see Warnings (5.1) ]" point to other parts of the leaflet.
_CROSS_REFERENCE = re.compile(
    r"\s*(?:\[\s*see\b[^\]]*\]|\(\s*\d+(?:\.\d+)*(?:\s*,\s*\d+(?:\.\d+)*)*\s*\))",
    re.IGNORECASE,
)


class LabelLookup(NamedTuple):
    status: str
    info: Optional[Dict[str, str]] = None


class FDAClient:
    """
    Queries the openFDA drug-label API for one generic name.

    openFDA indexes US generic names (USAN). Packaging sold in Nepal prints the
    INN, so the name is resolved before querying and the answer is renamed back
    afterwards -- a user who photographed a "Paracetamol" box should not be told
    about "acetaminophen".

    Resolution used to be a hardcoded ``if name == "paracetamol"``. It is now
    delegated to SynonymResolver, which covers the whole INN/USAN vocabulary.
    """

    BASE_URL = 'https://api.fda.gov/drug/label.json?search=openfda.generic_name:'

    def __init__(self, timeout: int = 10, resolver: Optional[SynonymResolver] = None):
        self.timeout = timeout
        self.resolver = resolver if resolver is not None else SynonymResolver()

    def query(self, generic_name: str) -> Optional[Dict[str, str]]:
        """The label details, or None for any reason. See :meth:`lookup`."""
        return self.lookup(generic_name).info

    def lookup(self, generic_name: str) -> LabelLookup:
        """The label details, or why there are none. Never raises."""
        try:
            logger.info(f"Querying FDA API for: {generic_name}")

            resolution = self.resolver.resolve(generic_name)
            query_name = resolution.resolved_name
            if resolution.changed:
                logger.info(
                    f"Resolved '{generic_name}' to '{query_name}' "
                    f"(via {resolution.source})"
                )

            # Percent-encode: generic names can contain spaces, e.g.
            # "dextromethorphan hydrobromide".
            resp = self._get(f'{self.BASE_URL}"{http_client.quote(query_name)}"&limit=3')

            if resp.status_code == 200:
                data = self._parse_response(resp.json(), query_name)
                if data is None:
                    return LabelLookup(NO_LABEL)
                # Report the drug under the name the user's package printed.
                if resolution.changed:
                    data = self._replace_generic_name(
                        data, query_name, resolution.source_name
                    )
                return LabelLookup(FOUND, data)

            logger.warning(f"FDA API returned status code: {resp.status_code}")
            # 404 is openFDA's answer for "no such label". Anything else is
            # the service failing, or refusing us for asking too often.
            return LabelLookup(NO_LABEL if resp.status_code == 404 else UNREACHABLE)
        except http_client.RequestException as e:
            logger.error(f"FDA request failed: {str(e)}")
            return LabelLookup(UNREACHABLE)
        except Exception as e:
            logger.exception(f"Exception in FDA query: {e}")
            return LabelLookup(UNREACHABLE)

    def _get(self, url: str):
        """GET, tried twice when the first failure was quick. A timeout is not
        repeated: someone is waiting, and it has already cost them ten seconds."""
        try:
            resp = http_client.get(url, timeout=self.timeout)
            if resp.status_code < 500:
                return resp
        except http_client.Timeout:
            raise
        except http_client.RequestException as e:
            logger.warning(f"FDA request failed, trying once more: {e}")
        time.sleep(RETRY_DELAY_SECONDS)
        return http_client.get(url, timeout=self.timeout)

    def _parse_response(self, json_data: dict, generic_name: str) -> Optional[Dict[str, str]]:
        try:
            res = self._best_label(json_data['results'], generic_name)

            # Only over-the-counter labels have "purpose" and "do not use".
            # Prescription labels say the same under these other titles.
            purpose = res.get('purpose', [''])[0]
            if not purpose:
                purpose = self._first_sentence(res.get('indications_and_usage', [''])[0])
            do_not_use = res.get('do_not_use', [''])[0]
            if not do_not_use:
                do_not_use = self._untitled(res.get('contraindications', [''])[0])

            # Split before lowercasing: the capitals show where a point begins.
            return {
                'generic_name': generic_name,
                'purpose': label_text.points(purpose, generic_name).lower(),
                'do_not_use': label_text.points(do_not_use, generic_name).lower()
            }
        except Exception as e:
            logger.error(f"FDA response parse error: {e}")
            return None

    @staticmethod
    def _best_label(results: list, generic_name: str) -> dict:
        """
        A label for this ingredient alone, if there is one.

        openFDA also returns combination products, whose warnings belong to the
        other ingredient as much as to this one.
        """
        def rank(label: dict):
            names = label.get('openfda', {}).get('generic_name', [])
            words = names[0].lower() if len(names) == 1 else ''
            alone = words.startswith(generic_name.lower()) and not re.search(
                r",|\band\b|/", words
            )
            has_text = any(label.get(key) for key in ('purpose', 'indications_and_usage'))
            return (not alone, not has_text)

        return min(results, key=rank)

    @staticmethod
    def _untitled(text: str) -> str:
        return label_text.mark_references(_SECTION_TITLE.sub('', text))

    @staticmethod
    def _first_sentence(text: str) -> str:
        """Usage sections run to pages; the first sentence says what it is for."""
        plain = _CROSS_REFERENCE.sub('', _SECTION_TITLE.sub('', text)).strip()
        first = re.split(r"(?<=[a-z)\]]\.)\s+(?=[A-Z0-9])", plain, maxsplit=1)[0]
        # The same words, with the breaks between points.
        length = len(re.findall(r"\w+", first))
        return re.match(rf"\W*(?:\w+\W*?){{{length}}}(?!\w)[^\w\s]*", FDAClient._untitled(text))[0]

    @staticmethod
    def _replace_generic_name(data: Dict[str, str], old: str, new: str) -> Dict[str, str]:
        """
        Swap one drug name for another throughout the response.

        Values arrive lowercased from _parse_response, so only the lowercase
        form can occur; the other cases are handled defensively in case that
        changes.
        """
        def replace_case(text: str) -> str:
            return (
                text.replace(old.lower(), new.lower())
                .replace(old.capitalize(), new.capitalize())
                .replace(old.upper(), new.upper())
            )

        return {k: replace_case(v) if isinstance(v, str) else v for k, v in data.items()}

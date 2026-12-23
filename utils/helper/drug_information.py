import logging
from typing import Dict, List, Optional
from .medicine_database import MedicineDatabase
from .fda_client import FOUND, UNREACHABLE, FDAClient, LabelLookup

logger = logging.getLogger("drug_information_service.py")

class DrugInformation:
    def __init__(self):
        self.database = MedicineDatabase()
        self.fda_client = FDAClient()

    def lookup(self, generic_name: str) -> LabelLookup:
        """Label details from the cache or openFDA, or why there are none."""
        info = self.database.get_medicine(generic_name)
        if info:
            return LabelLookup(FOUND, info)
        result = self.fda_client.lookup(generic_name)
        if result.info:
            self.database.save_medicine(result.info)
        elif result.status == UNREACHABLE:
            return self._outdated(generic_name)
        return result

    def _outdated(self, generic_name: str) -> LabelLookup:
        """Text saved by an older version is better than none."""
        info = self.database.get_medicine(generic_name, any_version=True)
        return LabelLookup(FOUND, info) if info else LabelLookup(UNREACHABLE)

    def lookup_all(self, drug_names: List[str]) -> List[LabelLookup]:
        """
        One result per name, in order, so a medicine that was recognised is
        never lost because its label was not found.
        """
        results: List[LabelLookup] = []
        unreachable = False
        for name in drug_names:
            if unreachable:
                # Each attempt can take ten seconds, so ask only the cache.
                info = self.database.get_medicine(name)
                results.append(LabelLookup(FOUND, info) if info else self._outdated(name))
                continue
            result = self.lookup(name)
            unreachable = result.status == UNREACHABLE
            results.append(result)
        return results

    def get_drug_info(self, generic_name: str) -> Optional[Dict[str, str]]:
        return self.lookup(generic_name).info

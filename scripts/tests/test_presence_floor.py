"""The warning of the validators that compare the three presence counts with their floors: m21 and d2, both languages.

A floor left far below the count it bounds refuses nothing: that many tests may disappear. Each scenario alters the
ratchet file of a fabricated checkout and runs the real validator. The lines expected are written once and asserted
against the ``.sh`` and the ``.ps1``, so both systems warn for the same keys and propose the same values.

The refusal of the same gap by the release rehearsal is held in test_validator_entry_refusals.
"""

from __future__ import annotations

import unittest

from test_validator_verdicts import TARGETS, PowerShell, Shell, Target
from validator_harness import (FABRICATED_ARCHITECTURE_TESTS, FABRICATED_GENERATED_TESTS, FABRICATED_RATCHETS,
                               FABRICATED_TESTS, RATCHETS_FILE, FabricatedCheckout, PlayedScenarios, Run)

MARGIN_KEY = "presenceFloorMarginMaximum"
MARGIN = int(FABRICATED_RATCHETS[MARGIN_KEY])
COUNTS = {"testsMinimum": FABRICATED_TESTS, "generatedTestsMinimum": FABRICATED_GENERATED_TESTS,
          "architectureTestsMinimum": FABRICATED_ARCHITECTURE_TESTS}


def floors(gap: int, *keys: str) -> dict[str, str]:
    return {key: str(COUNTS[key] - gap) for key in (keys or COUNTS)}


def warning(key: str) -> str:
    """The line a validator says for a floor one step further than the margin."""
    return (f"Forgotten presence floor {key}: count {COUNTS[key]}, floor {COUNTS[key] - MARGIN - 1}, gap {MARGIN + 1} "
            f"exceeds {MARGIN_KEY} {MARGIN}; write {key}={COUNTS[key] - MARGIN}")


def _scenario(changes: dict[str, str | None], actions: str = ""):
    def given(checkout, validate):
        checkout.ratchets(**changes)
        return {"extra": {"GITHUB_ACTIONS": actions}}
    return staticmethod(given)


class PresenceFloorContract(PlayedScenarios):
    target: Target
    interpreter: type

    @classmethod
    def setUpClass(cls) -> None:
        cls.interpreter.require()

    @classmethod
    def launch(cls, checkout: FabricatedCheckout, **options) -> Run:
        return cls.interpreter.run(checkout, cls.target, checkout.version, **options)

    def passed(self, scenario: str) -> tuple[FabricatedCheckout, Run, list[str]]:
        checkout, run = self.played(scenario)
        self.assertEqual(0, run.returncode, run.output)
        return checkout, run, checkout.summary(self.target.name).splitlines()

    def warnings_of(self, summary: list[str]) -> list[str]:
        return [line for line in summary if "presence floor" in line]

    given_a_gap_equal_to_the_margin = _scenario(floors(MARGIN))

    def test_a_gap_equal_to_the_margin_passes_without_a_warning(self) -> None:
        _, run, summary = self.passed("a_gap_equal_to_the_margin")

        self.assertFalse(run.says("presence floor"), run.output)
        self.assertEqual([], self.warnings_of(summary))

    given_an_architecture_floor_one_beyond = _scenario(floors(MARGIN + 1, "architectureTestsMinimum"))

    def test_a_gap_one_beyond_the_margin_warns_for_that_key_alone_and_writes_nothing(self) -> None:
        checkout, run, summary = self.passed("an_architecture_floor_one_beyond")

        self.assertEqual([warning("architectureTestsMinimum")], self.warnings_of(summary))
        self.assertTrue(run.says(warning("architectureTestsMinimum")), run.output)
        self.assertFalse(run.says("::warning::"), run.output)
        self.assertEqual("", checkout.git("status", "--porcelain"))
        self.assertIn(f"architectureTestsMinimum={COUNTS['architectureTestsMinimum'] - MARGIN - 1}",
                      (checkout.root / RATCHETS_FILE).read_text(encoding="utf-8").splitlines())

    given_three_floors_beyond_under_github_actions = _scenario(floors(MARGIN + 1), actions="true")

    def test_every_forgotten_floor_is_named_at_once_as_an_annotation_under_github_actions(self) -> None:
        _, run, summary = self.passed("three_floors_beyond_under_github_actions")

        self.assertEqual([warning(key) for key in COUNTS], self.warnings_of(summary))
        for key in COUNTS:
            self.assertTrue(run.says(f"::warning::{warning(key)}"), run.output)

    given_a_count_below_its_floor = _scenario({**floors(-1, "testsMinimum"),
                                               **floors(MARGIN + 1, "architectureTestsMinimum")})

    def test_a_count_below_its_floor_is_refused_as_a_regression(self) -> None:
        checkout, run = self.played("a_count_below_its_floor")

        self.assertNotEqual(0, run.returncode, run.output)
        self.assertTrue(run.says(f"regression: {FABRICATED_TESTS} < {FABRICATED_TESTS + 1}"), run.output)
        self.assertFalse(run.says("presence floor"), run.output)
        self.assertIsNone(checkout.summary(self.target.name))

    given_no_margin = _scenario({MARGIN_KEY: None})
    given_a_margin_of_zero = _scenario({MARGIN_KEY: "0"})
    given_a_margin_that_is_not_an_integer = _scenario({MARGIN_KEY: "1.5"})

    def refused_by_the_key(self, scenario: str, cause: str) -> None:
        checkout, run = self.played(scenario)
        self.assertNotEqual(0, run.returncode, run.output)
        self.assertTrue(run.says(cause), run.output)
        self.assertEqual([], checkout.builds(), "the refusal must come before the build is launched")
        self.assertIsNone(checkout.summary(self.target.name))

    def test_a_missing_margin_is_refused_by_its_key_without_a_default(self) -> None:
        self.refused_by_the_key("no_margin", f"Missing M21 quality ratchet: {MARGIN_KEY}")

    def test_a_margin_of_zero_is_refused_by_its_key(self) -> None:
        self.refused_by_the_key("a_margin_of_zero", f"M21 quality ratchet {MARGIN_KEY} must be a positive integer: '0'")

    def test_a_margin_that_is_not_an_integer_is_refused_by_its_key(self) -> None:
        self.refused_by_the_key("a_margin_that_is_not_an_integer",
                                f"M21 quality ratchet {MARGIN_KEY} must be a positive integer: '1.5'")


CASES = tuple(target for target in TARGETS if target.name in ("m21", "d2"))

SCRIPTS_UNDER_TEST = tuple(f"validate-{target.name}.{interpreter.extension}"
                           for target in CASES for interpreter in (Shell, PowerShell)
                           ) + ("lib/presence-floor.sh", "lib/Test-PresenceFloor.ps1")


def _declare() -> None:
    for target in CASES:
        for interpreter in (Shell, PowerShell):
            name = f"PresenceFloor{target.label}{interpreter.extension.capitalize()}Test"
            globals()[name] = type(name, (PresenceFloorContract, unittest.TestCase),
                                   {"target": target, "interpreter": interpreter, "__module__": __name__})


_declare()

if __name__ == "__main__":
    unittest.main()

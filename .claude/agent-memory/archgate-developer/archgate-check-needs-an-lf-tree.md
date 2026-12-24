---
name: archgate-check-needs-an-lf-tree
description: archgate check answers pass with total 0 on a CRLF checkout; a clone in LF gives the real verdict
metadata:
  type: feedback
---

Read `total` in the JSON of `archgate check`, not only `pass`. A total of 0 means that no rule ran.

**Why:** on a Windows checkout with CRLF endings, Archgate sees neither the front matter nor the section titles of an ADR, so it finds no rule and answers `"pass":true`.

**How to apply:** commit, then clone the branch into the session scratchpad with `git clone -c core.autocrlf=false -c core.eol=lf --single-branch -b <branch> file:///<repository>` and run `archgate check` there. See [[local-build-and-shell-traps]].

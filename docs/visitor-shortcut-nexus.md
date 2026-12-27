# Visitor ranks and progression shortcut on Nexus

Keep the existing progression shortcut and format both directions of ally visitor ranks with RankNameContent. A standalone Bedrock form must finish without navigating back or disturbing a newer timeout.

Before implementation three checks failed for Java component color, Bedrock formatting and standalone callbacks. Two more tests reproduced timeout cleanup deleting a replacement, including a new form registered synchronously by goBack.

Reviewed against 2785317b and c18f42b7. The shortcut checks navigation and opening generation on the server thread. A response only cancels its own menu timer. Each timeout claims its entry before navigation so it cannot clean up the next timer.

278 selected tests passed with no skips plus runtime and acceptance probe packaging. See menus-green26.csv. Bedrock callback wiring and label checks are source contracts. Timer tests run Kotlin with mocks. Actual client rendering and Floodgate scheduling remain unverified. No resource pack changes.

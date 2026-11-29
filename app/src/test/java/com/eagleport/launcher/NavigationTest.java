package com.eagleport.launcher;

import static org.junit.Assert.*;

import org.junit.Test;

public class NavigationTest {

  @Test
  public void nestedSettingsBackRestoresOrigin() {
    NavigationState n = new NavigationState();
    n.go("health");
    n.go("settings");
    n.go("welcome");
    assertEquals("settings", n.back());
    assertEquals("health", n.back());
    assertEquals("home", n.back());
  }

  @Test
  public void repeatedPageDoesNotDuplicateHistory() {
    NavigationState n = new NavigationState();
    n.go("library");
    assertFalse(n.go("library"));
    assertEquals("home", n.back());
  }

  @Test
  public void homeClearsHistory() {
    NavigationState n = new NavigationState();
    n.go("settings");
    n.go("control");
    n.go("home");
    assertEquals("home", n.back());
  }

  @Test
  public void rotationRetainsHistory() {
    NavigationState n = new NavigationState();
    n.go("health");
    n.go("settings");
    NavigationState restored = new NavigationState();
    restored.restore(n.current(), n.snapshot());
    assertEquals("health", restored.back());
  }

  @Test
  public void finalMainGestures() {
    assertEquals(
      "health",
      GestureRouter.resolve("home", -90, 4, -1, false, 180, 54)
    );
    assertEquals(
      "back",
      GestureRouter.resolve("settings", 90, 4, -1, false, 180, 54)
    );
    assertEquals(
      "library",
      GestureRouter.resolve("home", 2, -90, -1, false, 180, 54)
    );
    assertNull(GestureRouter.resolve("settings", 2, -90, -1, false, 180, 54));
  }

  @Test
  public void pageSpecificNavigation() {
    assertEquals(
      "notifications",
      GestureRouter.resolve("home", 100, 0, -1, false, 180, 54)
    );
    assertEquals(
      "control",
      GestureRouter.resolve("home", 0, 100, 3, false, 180, 54)
    );
    assertNull(GestureRouter.resolve("control", 100, 0, -1, false, 180, 54));
    assertNull(GestureRouter.resolve("health", -100, 0, -1, false, 180, 54));
    assertEquals(
      "back",
      GestureRouter.resolve("health", 100, 0, -1, false, 180, 54)
    );
  }

  @Test
  public void settingsTopEdgeKeepsScrolling() {
    assertNull(
      GestureRouter.resolve(
        "settings:Appearance",
        0,
        100,
        3,
        false,
        200,
        54,
        true
      )
    );
    assertEquals(
      "control",
      GestureRouter.resolve("home", 0, 100, 3, false, 200, 54, false)
    );
  }

  @Test
  public void bottomZonesWinOverInputs() {
    String[] expected = { "back", "home", "recents" };
    for (int i = 0; i < 3; i++) assertEquals(
      expected[i],
      GestureRouter.resolve("settings", 2, -60, i, true, 200, 54)
    );
  }

  @Test
  public void longPressAndSlidersDoNotNavigate() {
    assertNull(GestureRouter.resolve("home", -100, 0, -1, true, 200, 54));
    assertNull(GestureRouter.resolve("home", 100, 0, -1, false, 11000, 54));
    assertNull(GestureRouter.resolve("home", 10, 90, -1, false, 200, 54));
  }

  @Test
  public void bottomSidewaysDoesNotBecomePageGesture() {
    assertNull(GestureRouter.resolve("home", 100, 0, 0, false, 100, 54));
  }

  @Test
  public void releaseVersionComparison() {
    assertTrue(UpdateChecker.newer("v1.2.0", "1.1"));
    assertFalse(UpdateChecker.newer("v1.1.0", "1.1"));
    assertFalse(UpdateChecker.newer("v0.9", "1.1"));
    assertFalse(UpdateChecker.newer("unknown", "1.1"));
  }

  @Test
  public void scrollableHomeRetainsVerticalScrollingAndBottomPriority() {
    assertEquals(
      "library",
      GestureRouter.resolve("home", 0, -100, -1, false, 200, 54, true)
    );
    assertEquals(
      "health",
      GestureRouter.resolve("home", -100, 0, -1, false, 200, 54, true)
    );
    assertEquals(
      "home",
      GestureRouter.resolve("home", 0, -100, 1, true, 200, 54, true)
    );
  }
}

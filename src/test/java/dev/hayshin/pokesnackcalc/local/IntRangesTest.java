package dev.hayshin.pokesnackcalc.local;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class IntRangesTest {
   @Test
   void timeWithinFollowsCobblemonsNamedRanges() {
      assertTrue(IntRanges.timeWithin("midnight", "night"));
      assertTrue(IntRanges.timeWithin("night", "night"));
      assertTrue(IntRanges.timeWithin("dawn", "day,night"));
      // Cobblemon's morning starts at 23000, before day starts at 23460.
      assertFalse(IntRanges.timeWithin("morning", "day"));
      assertTrue(IntRanges.timeWithin("noon", "day"));
      assertFalse(IntRanges.timeWithin("night", "midnight"));
      assertFalse(IntRanges.timeWithin("twilight", "night"));
      assertFalse(IntRanges.timeWithin("dusk", "day"));
   }

   @Test
   void numericRangesAndUnknownSelectors() {
      assertTrue(IntRanges.timeWithin("1000-2000", "0-1500,1501-3000"));
      assertFalse(IntRanges.timeWithin("1000-2000", "0-1500,1600-3000"));
      assertFalse(IntRanges.timeWithin("nonsense", "any"));
   }

   @Test
   void timeOverlapsFollowsCobblemonsNamedRanges() {
      // Dawn (22300-23999) and morning (23000-23999) both reach into night (12542-23459).
      assertTrue(IntRanges.timeOverlaps("dawn", "night"));
      assertTrue(IntRanges.timeOverlaps("morning", "night"));
      assertTrue(IntRanges.timeOverlaps("night", "midnight"));
      assertTrue(IntRanges.timeOverlaps("day", "twilight"));
      assertFalse(IntRanges.timeOverlaps("day", "night"));
      assertFalse(IntRanges.timeOverlaps("noon", "midnight"));
      assertFalse(IntRanges.timeOverlaps("1000-2000", "2001-3000"));
   }

   @Test
   void timeOverlapsAssumesAnUnknownSelectorMayMatch() {
      assertTrue(IntRanges.timeOverlaps("nonsense", "night"));
   }
}

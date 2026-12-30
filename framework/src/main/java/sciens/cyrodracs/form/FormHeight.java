package sciens.cyrodracs.form;

/**
 * A form's height setting (renderables.md RN4 "Sharing the height", RN15.16
 * "3-9 built"; parley P12 A, P134 A; phase 3-9): {@code scroll} (the default,
 * as before: the form is as high as its content, at most 960 px wide, and the
 * page scrolls) or {@code fillWindow} (the form takes the window's height and
 * the editor area's width; its tables share the free height by their stretch
 * hints, 1 : 1 without hints; rows of input fields stay at most 960 px wide;
 * when the window is lower than the tables' minimum heights the form scrolls
 * as one page, never twice).
 */
public enum FormHeight {
    scroll, fillWindow
}

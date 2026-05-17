# Inheritance Lens

Inheritance Lens is an IntelliJ Platform plugin that makes inherited Java methods and fields visible from the child class you are editing.

It starts with compact inherited-member summaries to keep the editor quiet. Click a summary row to expand muted, non-editable ghost rows. The source file is never changed.

## What It Shows

### Ghost Rows

![Inheritance Lens ghost rows](docs/images/01-ghost-rows.png)

Ghost rows show inherited methods and fields inline in the child class. They use smaller, translucent text so they are easy to distinguish from code you actually wrote.

Ghost row style controls how much context each inherited row includes:

- `Signature only`: shows only the inherited signature, for example `protected String label(int);`.
- `Muted with inherited label`: shows the signature plus the source class, for example `protected String label(int);   // inherited from Base`.
- `Accent color`: shows the source label with stronger styling and a small accent bar.

### Summary

![Inheritance Lens summary](docs/images/02-summary.png)

Summary mode shows one compact line such as `[+] Inherited: 3 methods · 1 field`.

### Hybrid Mode

![Inheritance Lens hybrid mode](docs/images/03-hybrid.png)

Hybrid mode is the default. It starts collapsed with a summary row, then shows ghost rows when you click the summary.

### Settings

![Inheritance Lens settings](docs/images/04-settings.png)

Settings live under `Settings | Tools | Inheritance Lens`. You can choose the display mode, ghost row style, ancestry depth, member types, row limit, inherited text size, opacity, color, collapse behavior, and exclusions.

## Features

- Shows inherited Java methods and fields directly in child classes.
- Supports Ghost rows, summary-only, and Hybrid display modes.
- Starts with collapsed summaries by default to reduce visual clutter.
- Click a summary row to expand or collapse inherited ghost rows for that class.
- Click an inherited ghost row to navigate to the parent declaration.
- Excludes parent private members.
- Lets you limit ancestry depth and exclude classes or packages.
- Lets you choose between signature-only, muted source-label, and accent source-label ghost rows.
- Lets you tune inherited text size and opacity.
- Renders inherited content as editor inlays only; it does not edit source files.

## Local Testing

Run a sandbox IntelliJ IDEA instance with the plugin installed:

```bash
./gradlew runIde
```

In the sandbox IDE, create or open a Java project and test with:

```java
class BaseService {
    protected String logger;
    public void validate() {}
}

class InvoiceService extends BaseService {
    public void sendInvoice() {}
}
```

Expected behavior:

- By default, `InvoiceService` shows a compact inherited-member summary.
- Click the summary row to expand inherited ghost rows.
- Click the summary row again to collapse them.
- In Ghost rows mode, inherited rows appear inside `InvoiceService`.
- In summary-only mode, a compact inherited-member summary appears in `InvoiceService`.
- Clicking a ghost row navigates to `BaseService`.

To test the installable ZIP manually in a normal IDE:

```bash
./gradlew buildPlugin
```

Install `build/distributions/Inheritance Lens-0.1.0.zip` from `Settings | Plugins | Install Plugin from Disk...`.

## Build

```bash
./gradlew test
./gradlew verifyPlugin
./gradlew buildPlugin
```

## Publishing

Publishing instructions are in [docs/PUBLISHING.md](docs/PUBLISHING.md).

Marketplace screenshots are in [docs/images](docs/images).

## Scope

V1 supports Java source files. Kotlin support should be added as a separate provider because Kotlin properties, generated members, default interface behavior, and Java interop need language-specific handling.

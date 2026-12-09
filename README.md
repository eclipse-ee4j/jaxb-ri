[//]: # " Copyright (c) 2026 Contributors to the Eclipse Foundation. All rights reserved. "
[//]: # " Copyright (c) 2018, 2021 Oracle and/or its affiliates. All rights reserved. "
[//]: # "  "
[//]: # " This program and the accompanying materials are made available under the "
[//]: # " terms of the Eclipse Distribution License v. 1.0, which is available at "
[//]: # " http://www.eclipse.org/org/documents/edl-v10.php. "
[//]: # "  "
[//]: # " SPDX-License-Identifier: BSD-3-Clause "

# Eclipse Implementation of JAXB

[![Build Status](https://github.com/eclipse-ee4j/jaxb-ri/actions/workflows/maven.yml/badge.svg?branch=master)](https://github.com/eclipse-ee4j/jaxb-ri/actions/workflows/maven.yml?branch=master)

Jakarta XML Binding gives Java developers a standard, efficient way to map between
XML documents and Java objects, so they can work with XML without becoming XML
experts. This repository is the Eclipse open-source compatible implementation of
that specification and lets you:

- **Unmarshal** XML content into Java objects
- **Access and update** the Java representation
- **Marshal** the Java representation back into XML content

It also provides two tools: the **`xjc`** compiler, which generates the Java
classes that back a binding from an XML schema, and the **`jxc`** schema
generator, which does the reverse — producing XML schema from Java classes.

## Build requirements

- **Java SE 11 or newer**
- **Maven 3.9.0 or newer**

These minimum versions are also enforced by the `maven-enforcer-plugin` during the build.

## Build

From the `jaxb-ri` directory (where the Maven pom.xml lives):

```bash
mvn clean install
```

A few useful variations:

```bash
# Run the tests for a single module
mvn test -pl xjc

# Resolve dependencies from the staging repository
mvn clean install -Pstaged
```

## License

This project is released under the
[Eclipse Distribution License v. 1.0](http://www.eclipse.org/org/documents/edl-v10.php).
See [LICENSE.md](LICENSE.md) and
[NOTICE.md](NOTICE.md) for the full license text and third-party notices.

## Contributing

Contributions are welcome. Please review [CONTRIBUTING.md](CONTRIBUTING.md)
before submitting changes. Before a contribution can be accepted, contributors
must sign the
[Eclipse Contributor Agreement (ECA)](http://www.eclipse.org/legal/ECA.php).

## Links

* [Home page](https://eclipse-ee4j.github.io/jaxb-ri/)
* [Mailing list](https://accounts.eclipse.org/mailing-list/jaxb-impl-dev)
* [Slack](https://eclipsefoundationhq.slack.com/archives/C05HFLB5FTK)
* [Discussions](https://github.com/eclipse-ee4j/jaxb-ri/discussions)
* [Jakarta XML Binding Specification](https://jakarta.ee/specifications/xml-binding)
* [Jakarta XML Binding Specification project](https://github.com/eclipse-ee4j/jaxb-api)
* [Nightly build job](https://ci.eclipse.org/jaxb-impl/job/jaxb-ri-master-build/)

## Subprojects

- **`codemodel`** — a library for Java code generation
- **`xsom`** — the XML Schema Object Model, a library for parsing XML Schema
  documents and inspecting their contents
- **`txw`** — TXW2, a typed XML writer (a runtime plus a compiler that maps Java
  types and annotations to XML)
- **`external`** — RNGOM and relaxng-datatype, tools for working with RelaxNG.
- [iStack Commons](https://github.com/eclipse-ee4j/jaxb-istack-commons) - a set
  of shared Java utility code, Maven plugins, and build support
- [Fast Infoset](https://github.com/eclipse-ee4j/jaxb-fi) - an open source
  implementation of the [Fast Infoset Standard](https://www.itu.int/rec/T-REC-X.891/en)
- [DTD Parser](https://github.com/eclipse-ee4j/jaxb-dtd-parser) - SAX-like API
  for parsing XML DTDs
- [Extended StAX API](https://github.com/eclipse-ee4j/jaxb-stax-ex) - extensions
  to complement JSR-173 StAX API 

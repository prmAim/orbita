package ru.orbita.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.classfile.ClassFile;
import java.lang.classfile.constantpool.ClassEntry;
import java.lang.classfile.constantpool.Utf8Entry;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import ru.orbita.OrbitaApplication;

/** Scans production bytecode, including nested classes, without starting Spring or a database. */
class ArchitectureTest {
  private static final String ROOT = "ru/orbita/";
  private static final String PRECISION = ROOT + "persistence/PostgresTimestampPrecision";
  private static final Set<String> FROZEN =
      Set.of(
          ROOT + "operations/BackupService",
          ROOT + "operations/BackupSettings",
          ROOT + "operations/BackupWorker");
  private static final Set<String> COPY_APPLICATION =
      Set.of(ROOT + "copy/DurableSourceFeedJournal", ROOT + "copy/OrderEvidenceJournal");
  private static final Set<String> OTHER_DOMAIN =
      Set.of(
          ROOT + "control/ControlState", ROOT + "control/InstrumentState",
          ROOT + "control/CapitalEvidenceRules", ROOT + "journal/JournalEntry",
          ROOT + "valuation/ExactRub", PRECISION);
  // Descriptors and generic signatures, including arrays and annotation descriptors.
  private static final Pattern DESCRIPTOR = Pattern.compile("L([\\w$]+(?:/[\\w$]+)+)");

  record Bytecode(String name, Set<String> dependencies) {}

  static Bytecode read(byte[] bytes) {
    var model = ClassFile.of().parse(bytes);
    Set<String> dependencies = new TreeSet<>();
    for (var entry : model.constantPool()) {
      if (entry instanceof ClassEntry type && !type.asInternalName().startsWith("["))
        dependencies.add(type.asInternalName());
      if (entry instanceof Utf8Entry text) {
        var matcher = DESCRIPTOR.matcher(text.stringValue());
        while (matcher.find()) dependencies.add(matcher.group(1));
      }
    }
    return new Bytecode(model.thisClass().asInternalName(), dependencies);
  }

  static String owner(String name) {
    return name.split("\\$", 2)[0];
  }

  static boolean persistence(String name) {
    return name.startsWith(ROOT)
        && name.contains("/persistence/")
        && !owner(name).equals(PRECISION);
  }

  static boolean dataApi(String name) {
    return List.of(
            "jakarta/persistence/",
            "javax/persistence/",
            "org/hibernate/",
            "org/springframework/jdbc/",
            "org/springframework/orm/",
            "org/springframework/data/",
            "java/sql/",
            "javax/sql/",
            "org/postgresql/",
            "org/flywaydb/")
        .stream()
        .anyMatch(name::startsWith);
  }

  static boolean http(String name) {
    return name.startsWith(ROOT)
            && (name.contains("/api/")
                || name.contains("/web/dto/")
                || owner(name).endsWith("Controller"))
        || List.of(
                "org/springframework/web/",
                "org/springframework/http/",
                "jakarta/servlet/",
                "java/net/http/")
            .stream()
            .anyMatch(name::startsWith);
  }

  static boolean application(String name) {
    name = owner(name);
    return name.startsWith(ROOT)
        && (name.endsWith("Service")
            || COPY_APPLICATION.contains(name)
            || Set.of(
                    ROOT + "account/AccountProjection",
                    ROOT + "web/OwnerCredentials",
                    ROOT + "valuation/RubValuation",
                    ROOT + "control/TimeAuthority")
                .contains(name));
  }

  static boolean port(String name) {
    return owner(name).endsWith("Repository") && !persistence(name);
  }

  static boolean domain(String name) {
    name = owner(name);
    return OTHER_DOMAIN.contains(name)
        || name.startsWith(ROOT + "copy/")
            && !name.substring((ROOT + "copy/").length()).contains("/")
            && !application(name)
            && !port(name);
  }

  static List<String> violations(Bytecode type) {
    var failures = new ArrayList<String>();
    String source = owner(type.name());
    if (FROZEN.contains(source)) return failures;
    boolean controller =
        source.endsWith("Controller")
            || type.dependencies()
                .contains("org/springframework/web/bind/annotation/RestController")
            || type.dependencies().contains("org/springframework/stereotype/Controller");
    for (String target : type.dependencies()) {
      if (owner(target).equals(source)) continue;
      String reason = null;
      // The feed adapter classifies an upstream persistence failure; it performs no ORM access.
      boolean feedFailure =
          source.equals(ROOT + "broker/SourceExecutionFeed")
              && target.equals("jakarta/persistence/PersistenceException");
      if (!persistence(source) && dataApi(target) && !feedFailure)
        reason = "data API outside persistence adapter";
      // AlgorithmVersion fingerprints implementation class files; it does not call repositories.
      if (!persistence(source)
          && !source.equals(ROOT + "control/AlgorithmVersion")
          && persistence(target)) reason = "concrete persistence dependency";
      if (controller && port(target)) reason = "controller bypasses application service";
      if ((application(source)
              || port(source)
              || type.dependencies().contains("org/springframework/stereotype/Service"))
          && !FROZEN.contains(source)
          && http(target)) reason = "application/port depends on HTTP";
      if (domain(source)
          && (dataApi(target)
              || http(target)
              || persistence(target)
              || application(target)
              || port(target)
              || target.startsWith("org/springframework/")))
        reason = "domain depends on infrastructure/application";
      if (reason != null) failures.add(type.name() + " -> " + target + ": " + reason);
    }
    return failures;
  }

  @Test
  void allProductionClassesRespectBoundaries() throws Exception {
    Path classes =
        Path.of(
            OrbitaApplication.class.getProtectionDomain().getCodeSource().getLocation().toURI());
    var violations = new ArrayList<String>();
    var names = new TreeSet<String>();
    try (var paths = Files.walk(classes.resolve(ROOT))) {
      for (var path : paths.filter(p -> p.toString().endsWith(".class")).toList()) {
        var type = read(Files.readAllBytes(path));
        names.add(type.name());
        violations.addAll(violations(type));
      }
    }
    assertThat(names)
        .contains(
            ROOT + "copy/TradingService",
            ROOT + "control/ControlState",
            ROOT + "journal/persistence/JournalEntryEntity",
            ROOT + "web/ControlController");
    assertThat(names).containsAll(FROZEN);
    assertThat(violations).isEmpty();
  }
}

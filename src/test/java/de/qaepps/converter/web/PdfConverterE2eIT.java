package de.qaepps.converter.web;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.io.File;
import java.io.IOException;
import org.apache.commons.io.FileUtils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

/**
 * end-to-end tests with dockerized pdf-converter
 * <p>
 *
 * @author haege
 * @precondition image "ghaege/pdf-converter:latest" (docker build) and running docker-daemon
 */
@Tag("e2eTest")
@Testcontainers
class PdfConverterE2eIT {

  private static final Logger LOG = LoggerFactory.getLogger(PdfConverterE2eIT.class);

  private static final String API = "/convert/toPdf";
  private static final String TARGET_DIR = "build/converted/byDockerImage";
  private static final String PDF_CONVERTER_IMAGE = "ghaege/pdf-converter:latest";
  private static final int EXPOSED_PORT = 8100;

  private static String getUrl() {
    return "http://" + appContainer.getHost() + ":" + appContainer.getFirstMappedPort() + API;
  }

  @Container
  private static GenericContainer<?> appContainer = new GenericContainer(
      DockerImageName.parse(PDF_CONVERTER_IMAGE))
      .withExposedPorts(EXPOSED_PORT)
      .waitingFor(Wait.forLogMessage(".*Started PdfConverterApplication.*", 1));

  @Test
  void playWithRestClient() throws Exception {
    Resource file = new ClassPathResource("/officefiles/any.docx");
    HttpHeaders fileHeaders = new HttpHeaders();
    fileHeaders.setContentType(MediaType.APPLICATION_OCTET_STREAM);
    fileHeaders.setContentDispositionFormData("file", file.getFilename());

    MultiValueMap<String, Object> parts = new LinkedMultiValueMap<>();
    parts.add("file", new HttpEntity<>(file, fileHeaders));

    // test
    ResponseEntity<byte[]> response = RestClient.create().post()
        .uri(getUrl())
        .contentType(MediaType.MULTIPART_FORM_DATA)
        .body(parts)
        .retrieve()
        .toEntity(byte[].class);

    // validate
    assertNotNull(response);
    assertNotNull(response.getBody());
    assertThat(response.getStatusCode(), is(HttpStatus.OK));

    saveContentToFile("any.docx", response.getBody());
  }

  @ParameterizedTest
  @ValueSource(strings = {"any.docx", "any.dotx", "any.xlsx", "any.xltx"})
  @DisplayName("should convert office docs to pdf")
  void convertOfficeDocsToPdf(String filename) throws Exception {
    // prepare
    MultiValueMap<String, Object> parts = createParts("/officefiles/" + filename);

    // test
    ResponseEntity<byte[]> response = RestClient.create().post()
        .uri(getUrl())
        .contentType(MediaType.MULTIPART_FORM_DATA)
        .body(parts)
        .retrieve()
        .toEntity(byte[].class);

    // validate
    assertNotNull(response);
    assertNotNull(response.getBody());
    assertThat(response.getStatusCode(), is(HttpStatus.OK));

    saveContentToFile(filename, response.getBody());
  }

  @ParameterizedTest
  @ValueSource(strings = {"any.json", "any.txt", "any.xml", "any.xyz"})
  @DisplayName("should convert textfiles to pdf")
  void convertTextDocsToPdf(String filename) throws Exception {
    // prepare
    MultiValueMap<String, Object> parts = createParts("/textfiles/" + filename);

    // test
    ResponseEntity<byte[]> response = RestClient.create().post()
        .uri(getUrl())
        .contentType(MediaType.MULTIPART_FORM_DATA)
        .body(parts)
        .retrieve()
        .toEntity(byte[].class);

    // validate
    assertNotNull(response);
    assertNotNull(response.getBody());
    assertThat(response.getStatusCode(), is(HttpStatus.OK));

    saveContentToFile(filename, response.getBody());
  }

  @Test
  @DisplayName("should convert docx to pdf 500 times")
  void stressConverter() {
    // prepare
    MultiValueMap<String, Object> parts = createParts("/officefiles/" + "any.docx");

    // test
    int limit = 500;
    RestClient restClient = RestClient.create();
    ResponseEntity<byte[]> response;
    LOG.info("stress pdf-converter with {} conversions", limit);
    for (int i = 0; i < limit; i++) {
      long started = System.currentTimeMillis();
      response = restClient.post()
          .uri(getUrl())
          .contentType(MediaType.MULTIPART_FORM_DATA)
          .body(parts)
          .retrieve()
          .toEntity(byte[].class);
      LOG.info("conversion no {} took {} millis", i, System.currentTimeMillis() - started);

      assertNotNull(response);
      assertNotNull(response.getBody());
      assertThat(response.getStatusCode(), is(HttpStatus.OK));
    }
  }

  private MultiValueMap<String, Object> createParts(String fileName) {
    Resource file = new ClassPathResource(fileName);
    MultiValueMap<String, Object> parts = new LinkedMultiValueMap<>();
    parts.add("file", new HttpEntity<>(file, createHeaders(fileName)));

    return parts;
  }

  private HttpHeaders createHeaders(String filename) {
    HttpHeaders fileHeaders = new HttpHeaders();
    fileHeaders.setContentType(MediaType.APPLICATION_OCTET_STREAM);
    fileHeaders.setContentDispositionFormData("file", filename);

    return fileHeaders;
  }

  private void saveContentToFile(String filename, byte[] content) throws IOException {
    FileUtils.writeByteArrayToFile(new File(TARGET_DIR, filename + ".pdf"), content);
  }

}
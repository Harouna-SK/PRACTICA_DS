package baseNoStates;

import baseNoStates.requests.Request;
import baseNoStates.requests.RequestReader;
import baseNoStates.requests.RequestRefresh;
import baseNoStates.requests.RequestArea;

// IMPORTS NOUS PER LA VERSIÓ REAL
import baseNoStates.spaces.DirectoryAreas;
import baseNoStates.spaces.Area;
import baseNoStates.spaces.Partition;
import baseNoStates.spaces.Space;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import org.json.JSONArray;
import org.json.JSONObject;
// -------------------------------

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.ServerSocket;
import java.net.Socket;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.StringTokenizer;
import java.util.ArrayList; // Per si cal castejar llistes

/**
 * Clase singleton que implementa un servidor web HTTP simple.
 * Versió completa amb integració real de DirectoryAreas (sense Mocks).
 */
public class WebServer {
  private static final int PORT = 8080;
  private static final DateTimeFormatter formatter =
      DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm");

  private static WebServer instance;

  private WebServer() {
    try {
      ServerSocket serverConnect = new ServerSocket(PORT);
      System.out.println("Server started.\nListening for connections on port : " + PORT + " ...\n");
      while (true) {
        new SocketThread(serverConnect.accept());
      }
    } catch (IOException e) {
      System.err.println("Server Connection error : " + e.getMessage());
    }
  }

  public static synchronized WebServer getInstance() {
    if (instance == null) {
      instance = new WebServer();
    }
    return instance;
  }

  private class SocketThread extends Thread {
    private final Socket insocked;

    SocketThread(Socket insocket) {
      this.insocked = insocket;
      this.start();
    }

    @Override
    public void run() {
      BufferedReader in;
      PrintWriter out;
      String resource;

      try {
        in = new BufferedReader(new InputStreamReader(insocked.getInputStream()));
        out = new PrintWriter(insocked.getOutputStream());
        String input = in.readLine();

        if (input == null) return;

        System.out.println("sockedthread : " + input);

        StringTokenizer parse = new StringTokenizer(input);
        String method = parse.nextToken().toUpperCase();

        if (!method.equals("GET")) {
          System.out.println("501 Not Implemented : " + method + " method.");
        } else {
          resource = parse.nextToken();
          // Debug logs...
          // System.out.println("resource " + resource);

          parse = new StringTokenizer(resource, "/[?]=&");
          int i = 0;
          String[] tokens = new String[20];
          while (parse.hasMoreTokens()) {
            tokens[i] = parse.nextToken();
            i++;
          }

          Request request = makeRequest(tokens);
          if (request != null) {
            String typeRequest = tokens[0];
            // System.out.println("created request " + typeRequest);
            request.process();
            // System.out.println("processed request " + typeRequest);

            String answer = makeJsonAnswer(request);
            // System.out.println("answer\n" + answer);

            out.println(answer);
            out.flush();
          }
        }

        in.close();
        out.close();
        insocked.close();
      } catch (Exception e) {
        System.err.println("Exception : " + e);
        e.printStackTrace();
      }
    }

    private Request makeRequest(String[] tokens) {
      // Debug tokens
      // System.out.print("tokens : "); for (String t : tokens) if (t!=null) System.out.print(t + ", "); System.out.println();

      Request request;
      switch (tokens[0]) {
        case "refresh":
          request = new RequestRefresh();
          break;
        case "reader":
          request = makeRequestReader(tokens);
          break;
        case "area":
          request = makeRequestArea(tokens);
          break;
        case "get_children":
          // AQUÍ FEM LA PETICIÓ REAL
          String areaId = (tokens.length > 2 && tokens[2] != null) ? tokens[2] : "building";
          request = new RequestGetChildren(areaId);
          break;
        default:
          System.err.println("unknown request " + tokens[0]);
          request = null;
      }
      return request;
    }

    private RequestReader makeRequestReader(String[] tokens) {
      String credential = tokens[2];
      String action = tokens[4];
      LocalDateTime dateTime;
      try {
        String decodedDate = URLDecoder.decode(tokens[6], StandardCharsets.UTF_8.name());
        dateTime = LocalDateTime.parse(decodedDate, formatter);
      } catch (Exception e) {
        dateTime = LocalDateTime.now();
      }
      String doorId = tokens[8];
      return new RequestReader(credential, action, dateTime, doorId);
    }

    private RequestArea makeRequestArea(String[] tokens) {
      String credential = tokens[2];
      String action = tokens[4];
      LocalDateTime dateTime;
      try {
        String decodedDate = URLDecoder.decode(tokens[6], StandardCharsets.UTF_8.name());
        dateTime = LocalDateTime.parse(decodedDate, formatter);
      } catch (Exception e) {
        dateTime = LocalDateTime.now();
      }
      String areaId = tokens[8];
      return new RequestArea(credential, action, dateTime, areaId);
    }

    private String makeHeaderAnswer() {
      String answer = "";
      answer += "HTTP/1.0 200 OK\r\n";
      answer += "Content-type: application/json\r\n";
      answer += "Access-Control-Allow-Origin: *\r\n";
      answer += "\r\n";
      return answer;
    }

    private String makeJsonAnswer(Request request) {
      String answer = makeHeaderAnswer();
      answer += request.answerToJson().toString();
      return answer;
    }
  }

  // --- CLASSE DE PETICIÓ REAL (SENSE MOCK) ---
  // Aquesta classe busca l'àrea a DirectoryAreas i converteix l'objecte real a JSON.
  private static class RequestGetChildren implements Request {
    private final String areaId;
    private final JSONObject response;

    public RequestGetChildren(String areaId) {
      this.areaId = (areaId == null || areaId.isEmpty()) ? "building" : areaId;
      this.response = new JSONObject();
    }

    @Override
    public void process() {
      // 1. Busquem l'àrea real al directori (Singleton)
      Area area = DirectoryAreas.getInstance().findAreaById(areaId);

      if (area == null) {
        // Si no existeix, retornem error o objecte buit
        response.put("error", "Area not found: " + areaId);
        return;
      }

      // 2. Omplim les dades bàsiques
      response.put("id", area.getId());
      JSONArray jsonAreas = new JSONArray();
      JSONArray jsonDoors = new JSONArray();

      // 3. Determinem si és Partition o Space per llistar fills
      if (area instanceof Partition) {
        response.put("class", "partition");
        Partition partition = (Partition) area;

        // ATENCIÓ: Has de tenir un mètode getAreas() o getSubAreas() a Partition.java
        // Si els teus fills són privats i no tens getter, això fallarà.
        // Assumim que tens un getter o que l'atribut és accessible.
        for (Area child : partition.getSubAreas()) {
          JSONObject childJson = new JSONObject();
          childJson.put("id", child.getId());
          // Podríem afegir més info del fill si calgués
          jsonAreas.put(childJson);
        }

      } else if (area instanceof Space) {
        response.put("class", "space");
        Space space = (Space) area;

        // ATENCIÓ: Has de tenir un mètode getDoors() a Space.java
        for (baseNoStates.Door door : space.getDoors()) {
          JSONObject doorJson = new JSONObject();
          doorJson.put("id", door.getId());
          doorJson.put("closed", door.isClosed());
          doorJson.put("state", door.getStateName());
          jsonDoors.put(doorJson);
        }
      }

      response.put("areas", jsonAreas);
      response.put("access_doors", jsonDoors);
    }

    @Override
    public JSONObject answerToJson() {
      return response;
    }

    @Override
    public String toString() {
      return "GetChildren (Real) for " + areaId;
    }
  }
}
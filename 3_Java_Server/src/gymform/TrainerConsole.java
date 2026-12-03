package gymform;

import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.util.List;
import java.util.Scanner;

/**
 * RMI client used by the trainer (Unit 4.7 - 4.9).
 * Run it while ServerMain is running. It can run on the same laptop or another one.
 */
public class TrainerConsole {
    public static void main(String[] args) throws Exception {
        String host = args.length > 0 ? args[0] : "localhost";
        Registry registry = LocateRegistry.getRegistry(host, Config.RMI_PORT);
        TrainerService service = (TrainerService) registry.lookup(Config.RMI_NAME);
        System.out.println("Connected to TrainerService on " + host);

        Scanner in = new Scanner(System.in);
        while (true) {
            System.out.println();
            System.out.println("------ Trainer Console ------");
            System.out.println("1. Latest session report");
            System.out.println("2. Report for a session id");
            System.out.println("3. Live thigh + back angle");
            System.out.println("4. Connected devices");
            System.out.println("5. Worst 3 reps (current session)");
            System.out.println("6. Undo last rep");
            System.out.println("0. Exit");
            System.out.print("Choose: ");
            String choice = in.nextLine().trim();

            try {
                switch (choice) {
                    case "1": {
                        WorkoutReport r = service.getLatestReport();
                        System.out.println(r == null ? "No sessions yet." : r);
                        break;
                    }
                    case "2": {
                        System.out.print("Session id: ");
                        int id = Integer.parseInt(in.nextLine().trim());
                        WorkoutReport r = service.getSessionReport(id);
                        System.out.println(r == null ? "No such session." : r);
                        break;
                    }
                    case "3": {
                        System.out.printf("U1 thigh angle: %.1f deg%n", service.getLiveAngle("U1"));
                        float back = service.getLiveBackAngle("U1");
                        if (back < 0) System.out.println("U1 back lean : no back sensor");
                        else System.out.printf("U1 back lean : %.1f deg%n", back);
                        break;
                    }
                    case "4": {
                        List<String> devices = service.getActiveDevices();
                        System.out.println(devices.isEmpty() ? "No devices connected." : "Connected: " + devices);
                        break;
                    }
                    case "5": {
                        List<RepResult> worst = service.getWorstReps("U1", 3);
                        if (worst.isEmpty()) System.out.println("No reps in the current session.");
                        else worst.forEach(r -> System.out.println(" " + r));
                        break;
                    }
                    case "6": {
                        RepResult r = service.undoLastRep("U1");
                        System.out.println(r == null ? "Nothing to undo." : "Removed: " + r);
                        break;
                    }
                    case "0":
                        System.out.println("Bye!");
                        return;
                    default:
                        System.out.println("Invalid choice.");
                }
            } catch (Exception e) {
                System.out.println("Error: " + e.getMessage());
            }
        }
    }
}

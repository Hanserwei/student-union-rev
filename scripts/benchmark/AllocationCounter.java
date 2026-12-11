package benchmark;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.lang.management.ManagementFactory;
import javax.management.MBeanServerConnection;
import javax.management.ObjectName;
import javax.management.remote.JMXConnector;
import javax.management.remote.JMXConnectorFactory;
import javax.management.remote.JMXServiceURL;
import com.sun.tools.attach.VirtualMachine;

/** 经本机 JMX 读取 JVM 已入账的累计分配字节数，计数的可见时间由 JDK 决定。 */
final class AllocationCounter {
    static void main(String[] args) throws Exception {
        VirtualMachine vm = VirtualMachine.attach(args[0]);
        String address;
        try {
            address = vm.startLocalManagementAgent();
        } finally {
            vm.detach();
        }
        try (JMXConnector connector = JMXConnectorFactory.connect(new JMXServiceURL(address));
             BufferedReader input = new BufferedReader(new InputStreamReader(System.in))) {
            MBeanServerConnection server = connector.getMBeanServerConnection();
            ObjectName name = new ObjectName(ManagementFactory.THREAD_MXBEAN_NAME);
            System.out.println("READY");
            System.out.flush();
            while (input.readLine() != null) {
                System.out.println(server.getAttribute(name, "TotalThreadAllocatedBytes"));
                System.out.flush();
            }
        }
    }
}

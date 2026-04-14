# BlockchainIST

Distributed Systems Project 2026
  
**Group T36**

 
**Difficulty level: I am Death incarnate!**


### Code Identification

In all source files (namely in the *groupId*s of the POMs), replace __GXX__ with your group identifier. The group
identifier consists of either A or T followed by the group number - always two digits. This change is important for 
code dependency management, to ensure your code runs using the correct components and not someone else's.

### Team Members


| Number | Name              | User                               | Email                                               |
|--------|-------------------|------------------------------------|-----------------------------------------------------|
| 110003 | Bruno Madeira    | <https://github.com/brunomadeira05> | <mailto:brunoalexandremadeira@tecnico.ulisboa.pt>   |
| 109281 | Henrique Lhano   | <https://github.com/henriquelhano>  | <mailto:henrique.lhano@tecnico.ulisboa.pt>          |
| 111140 | Ricardo Fonseca  | <https://github.com/rfonsxca>       | <mailto:ricardofonseca2005@tecnico.ulisboa.pt>      |

## Getting Started

The overall system is made up of several modules.
The definition of messages and services is in _Contract_.

See the [Project Statement](https://github.com/tecnico-distsys/BlockchainIST-2026) for a complete domain and system description.

### Prerequisites

The Project is configured with Java 17 (which is only compatible with Maven >= 3.8), but if you want to use Java 11 you
can too -- just downgrade the version in the POMs.

To confirm that you have them installed and which versions they are, run in the terminal:

```s
javac -version
mvn -version
```

### Installation

To compile and install all modules:

```s
mvn clean install
```


### Run the sequencer

```s
mvn exec:java -Dexec.args="<port> [<N> <T_s>]"
```

### Run a node

```s
mvn exec:java -Dexec.args="<port> <organization> <sequencerHost:sequencerPort>"
```

### Run a client

```s
mvn exec:java -Dexec.args="<host>:<port>:<organization> [<host>:<port>:<organization> ...]"
```


## Built With

* [Maven](https://maven.apache.org/) - Build and dependency management tool;
* [gRPC](https://grpc.io/) - RPC framework.

### Final Grade
- First Part: 6.17 out of 7.00
- Second Part: 4.48 out of 7.00
- Third Part: 4.9 out of 6.00
- Final Grade: 15.55 out of 20.00
